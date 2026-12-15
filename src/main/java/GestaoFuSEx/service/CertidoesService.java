package GestaoFuSEx.service;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CertidoesService {

    private static final String TCU_URL_TEMPLATE =
            "https://certidoes-apf.apps.tcu.gov.br/api/rest/publico/certidoes/{cnpj}?seEmitirPDF=true";

    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final int LIMITE_CERTIDOES_RECENTES = 3;

    private final CertidoesRepository certidoesRepository;

    @Value("${certidoes.diretorio-base:./certidoes}")
    private String diretorioBase;

    private final RestClient restClient = RestClient.builder()
            .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.USER_AGENT, BROWSER_USER_AGENT)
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

    private void manterApenasTresMaisRecentes(String cnpj, CategoriaCertidao categoria) {
        List<CertidoesEntity> historico = certidoesRepository
                .findByCnpjAndCategoriaOrderByDataEmissaoDesc(cnpj, categoria);

        if (historico == null || historico.size() <= LIMITE_CERTIDOES_RECENTES) {
            return;
        }

        // Garante ordem decrescente por data de emissão (e ID como desempate)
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
            log.warn("Não foi possível excluir o arquivo PDF antigo '{}': {}", caminhoPdf, ex.getMessage());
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
            throw new IllegalStateException("Falha ao decodificar ou salvar o PDF da certidão TCU para o CNPJ " + cnpj, ex);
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