package GestaoFuSEx.service;

import GestaoFuSEx.auth.Sessao;
import GestaoFuSEx.entity.CategoriaCertidao;
import GestaoFuSEx.entity.CertidoesEntity;
import GestaoFuSEx.entity.SituacaoCertidao;
import GestaoFuSEx.repository.CertidoesRepository;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CertidoesService {

    private static final String TCU_URL_TEMPLATE =
            "https://certidoes-apf.apps.tcu.gov.br/api/rest/publico/certidoes/{cnpj}?seEmitirPDF=true";

    private static final String SICAF_CONSULTA_URL =
            "https://www3.comprasnet.gov.br/sicaf-web/private/geral/consultarSituacaoFornecedor.jsf";

    private static final String SICAF_ORIGIN = "https://www3.comprasnet.gov.br";

    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final int LIMITE_CERTIDOES_RECENTES = 3;
    private static final int MAX_PASSOS_PROXIMO_PASSO = 25;
    private static final int MAX_TENTATIVAS_RELATORIO = 3;

    private static final Pattern VIEW_STATE_INPUT_PATTERN = Pattern.compile(
            "name=[\"']javax\\.faces\\.ViewState[\"'][^>]*value=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern VIEW_STATE_VALUE_FIRST_PATTERN = Pattern.compile(
            "value=[\"']([^\"']+)[\"'][^>]*name=[\"']javax\\.faces\\.ViewState[\"']",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern VIEW_STATE_PARTIAL_UPDATE_PATTERN = Pattern.compile(
            "<update[^>]*id=[\"'][^\"']*ViewState[^\"']*[\"'][^>]*><!\\[CDATA\\[([^\\]]+)\\]\\]></update>",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern DETALHAR_LINK_ID_PATTERN = Pattern.compile(
            "id=[\"'](form:fornecedores:\\d+:detalharLink)[\"']",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern TODOS_DADOS_CARREGADOS_PATTERN = Pattern.compile(
            "todosDadosCarregados(?:\\\\?[\"'])?\\s*[:=]\\s*(true|false)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SUCESSO_PATTERN = Pattern.compile(
            "\\bsucesso(?:\\\\?[\"'])?\\s*[:=]\\s*(true|false)",
            Pattern.CASE_INSENSITIVE
    );

    private final CertidoesRepository certidoesRepository;
    private final Sessao sessao;

    @Value("${certidoes.diretorio-base:./certidoes}")
    private String diretorioBase;

    private final RestClient restClient = RestClient.builder()
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.USER_AGENT, BROWSER_USER_AGENT)
            .build();

    private final RestClient sicafRestClient = RestClient.builder()
            .build();

    @Transactional
    public CertidoesEntity consultarESalvarTcu(String cnpjInformado, String numeroNe) {
        String cnpjLimpo = normalizarCnpj(cnpjInformado);
        String neLimpa = (numeroNe != null && !numeroNe.isBlank()) ? numeroNe.trim() : "SEM_NE";

        TcuConsultaResponse response = restClient.get()
                .uri(TCU_URL_TEMPLATE, cnpjLimpo)
                .retrieve()
                .body(TcuConsultaResponse.class);

        if (response == null) {
            throw new IllegalStateException("Resposta vazia ao consultar a API do TCU para o CNPJ " + cnpjLimpo);
        }

        String caminhoPdf = salvarPdfSePresente(response.certidaoPDF(), cnpjLimpo, neLimpa);
        SituacaoCertidao situacaoConsolidada = resolverSituacao(response.certidoes());
        String resumoCertidoes = montarResumoObservacao(response.certidoes());

        CertidoesEntity entidade = CertidoesEntity.builder()
                .cnpj(cnpjLimpo)
                .razaoSocial(response.razaoSocial())
                .numeroNe(neLimpa)
                .categoria(CategoriaCertidao.CONSOLIDADA_TCU)
                .situacao(situacaoConsolidada)
                .emissor("TCU / CEIS / CNEP")
                .dataEmissao(LocalDateTime.now())
                .caminhoArquivoPdf(caminhoPdf)
                .observacao(resumoCertidoes)
                .build();

        CertidoesEntity salva = certidoesRepository.save(entidade);
        manterApenasTresMaisRecentes(cnpjLimpo, CategoriaCertidao.CONSOLIDADA_TCU);
        return salva;
    }

    @Transactional
    public CertidoesEntity consultarESalvarSicaf(String cnpjInformado, String numeroNe) {
        return consultarESalvarSicaf(cnpjInformado, numeroNe, null);
    }

    @Transactional
    public CertidoesEntity consultarESalvarSicaf(String cnpjInformado, String numeroNe, String viewStateOpcional) {
        String cookieSicaf = sessao.getCookieSicafObrigatorio();
        String userAgentSicaf = sessao.getUserAgentSicaf();

        String cnpjLimpo = normalizarCnpj(cnpjInformado);
        String cnpjFormatado = formatarCnpj(cnpjLimpo);
        String neLimpa = (numeroNe != null && !numeroNe.isBlank()) ? numeroNe.trim() : "SEM_NE";

        log.info("[SICAF] A iniciar emissão para CNPJ={} (formatado={}), NE={}", cnpjLimpo, cnpjFormatado, neLimpa);

        String viewStateAtual = (viewStateOpcional != null && !viewStateOpcional.isBlank())
                ? viewStateOpcional.trim()
                : buscarViewStateInicialSicaf(cookieSicaf, userAgentSicaf);
        log.info("[SICAF] ViewState inicial: {}", viewStateAtual);

        ResultadoPesquisaSicaf resultadoPesquisa = executarPesquisaSicaf(
                cnpjFormatado,
                viewStateAtual,
                cookieSicaf,
                userAgentSicaf
        );
        log.info("[SICAF] ViewState após pesquisa para CNPJ={}: {} (detalharLinkId={})",
                cnpjFormatado, resultadoPesquisa.viewState(), resultadoPesquisa.detalharLinkId());

        String viewStateDetalhado = executarDetalharFornecedorSicaf(
                cnpjFormatado,
                resultadoPesquisa.viewState(),
                resultadoPesquisa.detalharLinkId(),
                cookieSicaf,
                userAgentSicaf
        );
        log.info("[SICAF] ViewState após detalharLink para CNPJ={}: {}", cnpjFormatado, viewStateDetalhado);

        String viewStateProntoRelatorio = executarCicloProximoPassoSicaf(
                cnpjFormatado,
                viewStateDetalhado,
                resultadoPesquisa.detalharLinkId(),
                cookieSicaf,
                userAgentSicaf
        );
        log.info("[SICAF] ViewState pronto para relatório para CNPJ={}: {}", cnpjFormatado, viewStateProntoRelatorio);

        byte[] pdfBytes = executarAberturaRelatorioAteObterPdf(
                cnpjFormatado,
                viewStateProntoRelatorio,
                cookieSicaf,
                userAgentSicaf
        );
        log.info("[SICAF] PDF recebido com sucesso para CNPJ={} ({} bytes)", cnpjFormatado, pdfBytes.length);

        String caminhoPdf = salvarPdfSicaf(pdfBytes, cnpjLimpo, neLimpa);
        log.info("[SICAF] PDF guardado em: {}", caminhoPdf);

        CertidoesEntity entidade = CertidoesEntity.builder()
                .cnpj(cnpjLimpo)
                .numeroNe(neLimpa)
                .categoria(CategoriaCertidao.SICAF)
                .situacao(SituacaoCertidao.EMITIDA_NADA_CONSTA)
                .emissor("SICAF / ComprasNet")
                .dataEmissao(LocalDateTime.now())
                .caminhoArquivoPdf(caminhoPdf)
                .observacao("Situação do Fornecedor emitida via SICAF")
                .build();

        CertidoesEntity salva = certidoesRepository.save(entidade);
        manterApenasTresMaisRecentes(cnpjLimpo, CategoriaCertidao.SICAF);
        return salva;
    }

    private String buscarViewStateInicialSicaf(String cookieSicaf, String userAgentSicaf) {
        String html = sicafRestClient.get()
                .uri(SICAF_CONSULTA_URL)
                .header(HttpHeaders.COOKIE, cookieSicaf)
                .header(HttpHeaders.USER_AGENT, userAgentSicaf)
                .header(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .retrieve()
                .body(String.class);

        if (html == null || html.isBlank() || pareceTelaDeLoginOuSessaoExpirada(html)) {
            log.warn("[SICAF] GET inicial devolveu vazio ou ecrã de login/sessão expirada.");
            throw new IllegalStateException("Sessão do SICAF expirada ao abrir a tela de consulta. Atualize o Cookie.");
        }

        return extrairViewState(html, "GET inicial");
    }

    private ResultadoPesquisaSicaf executarPesquisaSicaf(
            String cnpjFormatado,
            String viewStateAtual,
            String cookieSicaf,
            String userAgentSicaf
    ) {
        MultiValueMap<String, String> formData = montarFormPesquisaSicaf(cnpjFormatado, viewStateAtual);

        String resposta = sicafRestClient.post()
                .uri(SICAF_CONSULTA_URL)
                .header(HttpHeaders.COOKIE, cookieSicaf)
                .header(HttpHeaders.USER_AGENT, userAgentSicaf)
                .header(HttpHeaders.ORIGIN, SICAF_ORIGIN)
                .header(HttpHeaders.REFERER, SICAF_CONSULTA_URL)
                .header(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formData)
                .retrieve()
                .body(String.class);

        if (resposta == null || resposta.isBlank() || pareceTelaDeLoginOuSessaoExpirada(resposta)) {
            log.warn("[SICAF] POST pesquisa devolveu vazio ou sessão expirada para CNPJ={}", cnpjFormatado);
            throw new IllegalStateException("Sessão do SICAF expirada ao pesquisar o CNPJ " + cnpjFormatado);
        }

        String novoViewState = extrairViewState(resposta, "POST pesquisa");
        String linkId = "form:fornecedores:0:detalharLink";
        Matcher linkMatcher = DETALHAR_LINK_ID_PATTERN.matcher(resposta);
        if (linkMatcher.find()) {
            linkId = linkMatcher.group(1);
        }

        return new ResultadoPesquisaSicaf(novoViewState, linkId);
    }

    private MultiValueMap<String, String> montarFormPesquisaSicaf(String cnpjFormatado, String viewState) {
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("form", "form");
        formData.add("form:pesq:tipoPessoaPesquisa", "PESSOA_JURIDICA");
        formData.add("form:pesq:cnpjPesquisa", cnpjFormatado);
        formData.add("form:pesq:nomePesquisa", "");
        formData.add("form:pesq:botoesPesqPessoaId:btnPesquisar", "");
        formData.add("javax.faces.ViewState", viewState);
        return formData;
    }

    private String executarDetalharFornecedorSicaf(
            String cnpjFormatado,
            String viewStatePesquisado,
            String detalharLinkId,
            String cookieSicaf,
            String userAgentSicaf
    ) {
        MultiValueMap<String, String> formData = montarFormDetalharFornecedorSicaf(
                cnpjFormatado,
                viewStatePesquisado,
                detalharLinkId
        );

        String resposta = executarPostAjaxSicaf(formData, cookieSicaf, userAgentSicaf);

        if (resposta == null || resposta.isBlank() || pareceTelaDeLoginOuSessaoExpirada(resposta)) {
            log.warn("[SICAF] POST detalharLink devolveu vazio ou sessão expirada para CNPJ={}", cnpjFormatado);
            throw new IllegalStateException("Sessão do SICAF expirada ao detalhar fornecedor para o CNPJ " + cnpjFormatado);
        }

        String novoViewState = tentarExtrairViewStateSemFalhar(resposta);
        return (novoViewState != null && !novoViewState.isBlank()) ? novoViewState : viewStatePesquisado;
    }

    private String executarCicloProximoPassoSicaf(
            String cnpjFormatado,
            String viewStateInicial,
            String detalharLinkId,
            String cookieSicaf,
            String userAgentSicaf
    ) {
        String prefixoLinha = detalharLinkId.replace(":detalharLink", "");
        String sourceProximoPasso = prefixoLinha + ":situacaoProximoPasso";
        String renderColuna = prefixoLinha + ":detalharColumn";
        String viewStateCorrente = viewStateInicial;

        for (int passo = 1; passo <= MAX_PASSOS_PROXIMO_PASSO; passo++) {
            MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
            formData.add("javax.faces.partial.ajax", "true");
            formData.add("javax.faces.source", sourceProximoPasso);
            formData.add("javax.faces.partial.execute", "@all");
            formData.add("javax.faces.partial.render", renderColuna);
            formData.add(sourceProximoPasso, sourceProximoPasso);
            formData.add("form", "form");
            formData.add("form:pesq:tipoPessoaPesquisa", "PESSOA_JURIDICA");
            formData.add("form:pesq:cnpjPesquisa", cnpjFormatado);
            formData.add("form:pesq:nomePesquisa", "");
            formData.add("javax.faces.ViewState", viewStateCorrente);

            String resposta = executarPostAjaxSicaf(formData, cookieSicaf, userAgentSicaf);
            if (resposta == null || resposta.isBlank() || pareceTelaDeLoginOuSessaoExpirada(resposta)) {
                throw new IllegalStateException("Sessão do SICAF expirada durante situacaoProximoPasso para CNPJ " + cnpjFormatado);
            }

            String proximoViewState = tentarExtrairViewStateSemFalhar(resposta);
            if (proximoViewState != null && !proximoViewState.isBlank()) {
                viewStateCorrente = proximoViewState;
            }

            Boolean sucesso = extrairBooleano(SUCESSO_PATTERN, resposta);
            Boolean todosDadosCarregados = extrairBooleano(TODOS_DADOS_CARREGADOS_PATTERN, resposta);

            log.info("[SICAF] Passo {} situacaoProximoPasso (CNPJ={}): sucesso={}, todosDadosCarregados={}, viewState={}",
                    passo, cnpjFormatado, sucesso, todosDadosCarregados, viewStateCorrente);

            if (Boolean.FALSE.equals(sucesso)) {
                log.warn("[SICAF] situacaoProximoPasso devolveu sucesso=false no passo {}. Trecho: {}",
                        passo, resumirTexto(resposta, 600));
                break;
            }

            if (Boolean.TRUE.equals(todosDadosCarregados)) {
                return viewStateCorrente;
            }
        }

        return viewStateCorrente;
    }

    private String executarPostAjaxSicaf(
            MultiValueMap<String, String> formData,
            String cookieSicaf,
            String userAgentSicaf
    ) {
        return sicafRestClient.post()
                .uri(SICAF_CONSULTA_URL)
                .header(HttpHeaders.COOKIE, cookieSicaf)
                .header(HttpHeaders.USER_AGENT, userAgentSicaf)
                .header(HttpHeaders.ORIGIN, SICAF_ORIGIN)
                .header(HttpHeaders.REFERER, SICAF_CONSULTA_URL)
                .header("Faces-Request", "partial/ajax")
                .header("X-Requested-With", "XMLHttpRequest")
                .header(HttpHeaders.ACCEPT, "application/xml, text/xml, */*; q=0.01")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formData)
                .retrieve()
                .body(String.class);
    }

    private Boolean extrairBooleano(Pattern pattern, String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        Matcher matcher = pattern.matcher(texto);
        if (matcher.find()) {
            return Boolean.parseBoolean(matcher.group(1));
        }
        return null;
    }

    private MultiValueMap<String, String> montarFormDetalharFornecedorSicaf(
            String cnpjFormatado,
            String viewState,
            String detalharLinkId
    ) {
        String colunaId = detalharLinkId.replace(":detalharLink", ":detalharColumn");
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("javax.faces.partial.ajax", "true");
        formData.add("javax.faces.source", detalharLinkId);
        formData.add("javax.faces.partial.execute", "@all");
        formData.add("javax.faces.partial.render", colunaId);
        formData.add(detalharLinkId, detalharLinkId);
        formData.add("form", "form");
        formData.add("form:pesq:tipoPessoaPesquisa", "PESSOA_JURIDICA");
        formData.add("form:pesq:cnpjPesquisa", cnpjFormatado);
        formData.add("form:pesq:nomePesquisa", "");
        formData.add("javax.faces.ViewState", viewState);
        return formData;
    }

    private byte[] executarAberturaRelatorioAteObterPdf(
            String cnpjFormatado,
            String viewStateInicialRelatorio,
            String cookieSicaf,
            String userAgentSicaf
    ) {
        String viewStateCorrente = viewStateInicialRelatorio;
        String ultimoTrechoHtml = "";
        MediaType ultimoContentType = null;

        for (int tentativa = 1; tentativa <= MAX_TENTATIVAS_RELATORIO; tentativa++) {
            MultiValueMap<String, String> formData = montarFormRelatorioSicaf(cnpjFormatado, viewStateCorrente);

            ResponseEntity<byte[]> response = sicafRestClient.post()
                    .uri(SICAF_CONSULTA_URL)
                    .header(HttpHeaders.COOKIE, cookieSicaf)
                    .header(HttpHeaders.USER_AGENT, userAgentSicaf)
                    .header(HttpHeaders.ORIGIN, SICAF_ORIGIN)
                    .header(HttpHeaders.REFERER, SICAF_CONSULTA_URL)
                    .header(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,application/pdf,*/*;q=0.8")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData)
                    .retrieve()
                    .toEntity(byte[].class);

            byte[] corpo = response.getBody();
            ultimoContentType = response.getHeaders().getContentType();
            log.info("[SICAF] Tentativa {} abrirRelatorio (CNPJ={}): status={}, contentType={}, bytes={}, viewState={}",
                    tentativa, cnpjFormatado, response.getStatusCode(), ultimoContentType,
                    corpo != null ? corpo.length : 0, viewStateCorrente);

            if (corpo == null || corpo.length == 0) {
                throw new IllegalStateException("Resposta vazia ao gerar o PDF da Situação do Fornecedor no SICAF.");
            }

            boolean isPdfMime = ultimoContentType != null
                    && "application/pdf".equalsIgnoreCase(ultimoContentType.getSubtype());
            boolean isPdfHeader = comecaComAssinaturaPdf(corpo);

            if (isPdfMime || isPdfHeader) {
                return corpo;
            }

            String html = new String(corpo, StandardCharsets.UTF_8);
            ultimoTrechoHtml = resumirTexto(html, 900);

            if (pareceTelaDeLoginOuSessaoExpirada(html)) {
                throw new IllegalStateException("Sessão do SICAF expirada ao emitir o PDF. Atualize o Cookie.");
            }

            String proximoViewState = tentarExtrairViewStateSemFalhar(html);
            if (proximoViewState != null && !proximoViewState.isBlank()) {
                log.info("[SICAF] Capturado novo ViewState na tentativa {}: {}", tentativa, proximoViewState);
                viewStateCorrente = proximoViewState;
            } else {
                log.warn("[SICAF] Nenhum novo ViewState encontrado na tentativa {}. Trecho HTML: {}",
                        tentativa, ultimoTrechoHtml);
                break;
            }
        }

        log.warn("[SICAF] Não devolveu PDF após {} tentativa(s) para CNPJ={}. Último contentType={}, trecho={}",
                MAX_TENTATIVAS_RELATORIO, cnpjFormatado, ultimoContentType, ultimoTrechoHtml);
        throw new IllegalStateException(
                "O SICAF não devolveu um ficheiro PDF válido (Content-Type: " + ultimoContentType
                        + "). Verifique o ViewState e o estado da consulta."
        );
    }

    private MultiValueMap<String, String> montarFormRelatorioSicaf(String cnpjFormatado, String viewState) {
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("form", "form");
        formData.add("form:pesq:tipoPessoaPesquisa", "PESSOA_JURIDICA");
        formData.add("form:pesq:cnpjPesquisa", cnpjFormatado);
        formData.add("form:pesq:nomePesquisa", "");
        formData.add("form:componentAbrirRelatorio:abrirRelatorio", "");
        formData.add("javax.faces.ViewState", viewState);
        return formData;
    }

    private String extrairViewState(String conteudo, String etapa) {
        String extraido = tentarExtrairViewStateSemFalhar(conteudo);
        if (extraido != null && !extraido.isBlank()) {
            return extraido;
        }
        log.warn("[SICAF] Falha ao extrair ViewState na etapa '{}'. Trecho recebido: {}",
                etapa, resumirTexto(conteudo, 600));
        throw new IllegalStateException("Não foi possível extrair o javax.faces.ViewState na etapa: " + etapa);
    }

    private String tentarExtrairViewStateSemFalhar(String conteudo) {
        if (conteudo == null || conteudo.isBlank()) {
            return null;
        }
        Matcher partialMatcher = VIEW_STATE_PARTIAL_UPDATE_PATTERN.matcher(conteudo);
        if (partialMatcher.find()) {
            return partialMatcher.group(1).trim();
        }
        Matcher inputMatcher = VIEW_STATE_INPUT_PATTERN.matcher(conteudo);
        if (inputMatcher.find()) {
            return inputMatcher.group(1).trim();
        }
        Matcher valueFirstMatcher = VIEW_STATE_VALUE_FIRST_PATTERN.matcher(conteudo);
        if (valueFirstMatcher.find()) {
            return valueFirstMatcher.group(1).trim();
        }
        return null;
    }

    private String resumirTexto(String texto, int limite) {
        if (texto == null) {
            return "null";
        }
        String limpo = texto.replaceAll("\\s+", " ").trim();
        return limpo.length() <= limite ? limpo : limpo.substring(0, limite) + "...";
    }

    private boolean pareceTelaDeLoginOuSessaoExpirada(String conteudo) {
        String lower = conteudo.toLowerCase();
        return lower.contains("acesso.gov.br")
                || lower.contains("gov.br/login")
                || lower.contains("sessão expirada")
                || lower.contains("sessao expirada")
                || lower.contains("efetuar login");
    }

    private boolean comecaComAssinaturaPdf(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        return bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
    }

    private String salvarPdfSicaf(byte[] pdfBytes, String cnpj, String numeroNe) {
        try {
            Path pastaDestino = Paths.get(diretorioBase, sanitizarSegmentoPath(numeroNe));
            Files.createDirectories(pastaDestino);

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String nomeArquivo = String.format("01_SICAF_%s_%s.pdf", cnpj, timestamp);
            Path arquivoFinal = pastaDestino.resolve(nomeArquivo);

            Files.write(arquivoFinal, pdfBytes);
            return arquivoFinal.toAbsolutePath().toString();
        } catch (IOException ex) {
            throw new IllegalStateException("Falha ao guardar o ficheiro PDF do SICAF para o CNPJ " + cnpj, ex);
        }
    }

    private String formatarCnpj(String cnpjLimpo) {
        return cnpjLimpo.replaceAll(
                "(\\d{2})(\\d{3})(\\d{3})(\\d{4})(\\d{2})",
                "$1.$2.$3/$4-$5"
        );
    }

    private void manterApenasTresMaisRecentes(String cnpj, CategoriaCertidao categoria) {
        List<CertidoesEntity> historico = certidoesRepository
                .findByCnpjAndCategoriaOrderByDataEmissaoDesc(cnpj, categoria);

        if (historico == null || historico.size() <= LIMITE_CERTIDOES_RECENTES) {
            return;
        }

        List<CertidoesEntity> ordenadas = historico.stream()
                .sorted(Comparator
                        .comparing(CertidoesEntity::getDataEmissao, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(CertidoesEntity::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        List<CertidoesEntity> excedentes = ordenadas.subList(LIMITE_CERTIDOES_RECENTES, ordenadas.size());

        for (CertidoesEntity antiga : excedentes) {
            excluirPdfSeExistir(antiga.getCaminhoArquivoPdf());
        }

        certidoesRepository.deleteAll(excedentes);
    }

    private void excluirPdfSeExistir(String caminhoPdf) {
        if (caminhoPdf == null || caminhoPdf.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Paths.get(caminhoPdf));
        } catch (IOException ex) {
            log.warn("Não foi possível excluir o ficheiro PDF antigo '{}': {}", caminhoPdf, ex.getMessage());
        }
    }

    private String normalizarCnpj(String cnpj) {
        if (cnpj == null) {
            throw new IllegalArgumentException("CNPJ não pode ser nulo.");
        }
        String apenasDigitos = cnpj.replaceAll("\\D", "");
        if (apenasDigitos.length() != 14) {
            throw new IllegalArgumentException("CNPJ inválido. Informe exatamente 14 dígitos.");
        }
        return apenasDigitos;
    }

    private String salvarPdfSePresente(String certidaoPdfBase64, String cnpj, String numeroNe) {
        if (certidaoPdfBase64 == null || certidaoPdfBase64.isBlank()) {
            log.warn("Campo certidaoPDF vazio/nulo para CNPJ {}", cnpj);
            return null;
        }

        try {
            byte[] pdfBytes = Base64.getDecoder().decode(certidaoPdfBase64.trim());
            Path pastaDestino = Paths.get(diretorioBase, sanitizarSegmentoPath(numeroNe));
            Files.createDirectories(pastaDestino);

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String nomeArquivo = String.format("03_TCU_CEIS_CNEP_%s_%s.pdf", cnpj, timestamp);
            Path arquivoFinal = pastaDestino.resolve(nomeArquivo);

            Files.write(arquivoFinal, pdfBytes);
            return arquivoFinal.toAbsolutePath().toString();
        } catch (IllegalArgumentException | IOException ex) {
            throw new IllegalStateException("Falha ao descodificar ou guardar o PDF da certidão TCU para o CNPJ " + cnpj, ex);
        }
    }

    private String sanitizarSegmentoPath(String valor) {
        return valor.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private SituacaoCertidao resolverSituacao(List<TcuItemCertidao> itens) {
        if (itens == null || itens.isEmpty()) {
            return SituacaoCertidao.INDISPONIVEL;
        }

        boolean possuiConsta = itens.stream()
                .anyMatch(item -> "CONSTA".equalsIgnoreCase(item.situacao()));
        if (possuiConsta) {
            return SituacaoCertidao.COM_PENDENCIA;
        }

        boolean possuiNadaConsta = itens.stream()
                .anyMatch(item -> "NADA_CONSTA".equalsIgnoreCase(item.situacao()));
        if (possuiNadaConsta) {
            return SituacaoCertidao.EMITIDA_NADA_CONSTA;
        }

        return SituacaoCertidao.INDISPONIVEL;
    }

    private String montarResumoObservacao(List<TcuItemCertidao> itens) {
        if (itens == null || itens.isEmpty()) {
            return null;
        }
        return itens.stream()
                .map(item -> String.format("%s (%s): %s", item.tipo(), item.emissor(), item.situacao()))
                .collect(Collectors.joining(" | "));
    }

    private record ResultadoPesquisaSicaf(String viewState, String detalharLinkId) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TcuConsultaResponse(
            String certidaoPDF,
            String cnpj,
            String razaoSocial,
            String nomeFantasia,
            String uf,
            Boolean seCnpjEncontradoNaBaseTcu,
            List<TcuItemCertidao> certidoes
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TcuItemCertidao(
            String tipo,
            String emissor,
            String descricao,
            String situacao,
            String dataHoraEmissao,
            String linkConsultaManual,
            String observacao
    ) {}
}