package GestaoFuSEx.service;

import GestaoFuSEx.DTO.SincronizacaoResultadoDTO;
import GestaoFuSEx.entity.EmpenhoEntity;
import GestaoFuSEx.entity.OcsEntity;
import GestaoFuSEx.repository.FornecedorRepository;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class PlanilhaSincronizacaoService {

    private static final String ABA_CONTROLE_CONTRATUAL = "ControleContratual";
    private static final String ABA_OCS_EMPENHADAS = "OCS Empenhadas";

    private final OcsService ocsService;
    private final EmpenhoService empenhoService;
    private final FornecedorRepository fornecedorRepository;

    @Value("${app.planilha.google-sheets-url:}")
    private String urlPlanilhaPadrao;

    public PlanilhaSincronizacaoService(
            OcsService ocsService,
            EmpenhoService empenhoService,
            FornecedorRepository fornecedorRepository
    ) {
        this.ocsService = ocsService;
        this.empenhoService = empenhoService;
        this.fornecedorRepository = fornecedorRepository;
    }

    @Transactional
    public SincronizacaoResultadoDTO sincronizarPlanilha(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Envie um arquivo Excel (.xlsx) válido.");
        }

        try (InputStream is = arquivo.getInputStream()) {
            return processarInputStream(is);
        } catch (IOException e) {
            throw new RuntimeException("Erro ao ler o arquivo Excel: " + e.getMessage(), e);
        }
    }

    @Transactional
    public SincronizacaoResultadoDTO sincronizarPorUrl(String urlCustomizada) {
        String urlAlvo = (urlCustomizada != null && !urlCustomizada.isBlank())
                ? normalizarUrlGoogleSheets(urlCustomizada.trim())
                : urlPlanilhaPadrao;

        if (urlAlvo == null || urlAlvo.isBlank()) {
            throw new IllegalArgumentException("URL da planilha não informada.");
        }

        try {
            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(urlAlvo))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();

            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());

            if (response.statusCode() != 200) {
                throw new RuntimeException("Falha ao baixar planilha do Google Sheets. HTTP status: " + response.statusCode());
            }

            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (contentType.contains("text/html")) {
                throw new RuntimeException(
                        "O Google retornou uma página HTML em vez do .xlsx. Verifique se a planilha está compartilhada como 'Qualquer pessoa com o link (Leitor)'."
                );
            }

            try (InputStream is = response.body()) {
                return processarInputStream(is);
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new RuntimeException("Erro ao baixar planilha do Google Sheets: " + e.getMessage(), e);
        }
    }

    private SincronizacaoResultadoDTO processarInputStream(InputStream is) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(is)) {
            DataFormatter formatter = new DataFormatter(new Locale("pt", "BR"));
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            int ocsProcessadas = 0;
            Sheet abaContratos = encontrarAbaIgnorandoEspacos(workbook, ABA_CONTROLE_CONTRATUAL);
            if (abaContratos != null) {
                ocsProcessadas = processarAbaContratos(abaContratos, formatter, evaluator);
            }

            int empenhosProcessados = 0;
            Sheet abaEmpenhos = encontrarAbaIgnorandoEspacos(workbook, ABA_OCS_EMPENHADAS);
            if (abaEmpenhos != null) {
                empenhosProcessados = processarAbaEmpenhos(abaEmpenhos, formatter, evaluator);
            }

            if (abaContratos == null && abaEmpenhos == null) {
                throw new IllegalArgumentException(
                        "Nenhuma das abas esperadas ('ControleContratual' ou 'OCS Empenhadas') foi encontrada na planilha."
                );
            }

            return new SincronizacaoResultadoDTO(
                    ocsProcessadas,
                    empenhosProcessados,
                    "Sincronização concluída com sucesso."
            );
        }
    }

    private String normalizarUrlGoogleSheets(String url) {
        var matcher = java.util.regex.Pattern.compile("/spreadsheets/d/([a-zA-Z0-9-_]+)").matcher(url);
        if (matcher.find()) {
            return "https://docs.google.com/spreadsheets/d/" + matcher.group(1) + "/export?format=xlsx";
        }
        return url;
    }

    private Sheet encontrarAbaIgnorandoEspacos(Workbook workbook, String nomeEsperado) {
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            String nomeAtual = workbook.getSheetName(i).trim();
            if (nomeAtual.equalsIgnoreCase(nomeEsperado.trim())) {
                return workbook.getSheetAt(i);
            }
        }
        return null;
    }

    private int processarAbaContratos(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        final int colNumeroOcs = 0;
        final int colNome = 1;
        final int colCnpj = 2;
        final int colNup = 3;
        final int colEspecialidade = 4;
        final int colEmail = 5;

        int linhaInicial = 18; // Linha 19 na planilha (índice 0-based = 18)
        int linhaLimite = Math.min(sheet.getLastRowNum(), 49); // Lê até a linha 50 (índice 0-based = 49)
        int processados = 0;

        for (int r = linhaInicial; r <= linhaLimite; r++) {
            Row row = sheet.getRow(r);
            if (row == null || linhaVazia(row, formatter, evaluator)) {
                continue;
            }

            String nome = lerTexto(row, colNome, formatter, evaluator);
            String numeroOcs = lerTexto(row, colNumeroOcs, formatter, evaluator);
            if (nome == null || nome.isBlank() || nome.equals("-") || nome.equals("—")) {
                continue;
            }

            String cnpjLimpo = apenasDigitos(lerTexto(row, colCnpj, formatter, evaluator));
            if (cnpjLimpo != null && cnpjLimpo.isBlank()) {
                cnpjLimpo = null;
            }

            OcsEntity ocs = new OcsEntity();
            ocs.setNumeroOcs(vazioParaNull(numeroOcs));
            ocs.setNome(nome.trim());
            ocs.setCnpj(cnpjLimpo);
            ocs.setNup(vazioParaNull(lerTexto(row, colNup, formatter, evaluator)));
            ocs.setEspecialidade(vazioParaNull(lerTexto(row, colEspecialidade, formatter, evaluator)));
            ocs.setEmail(vazioParaNull(lerTexto(row, colEmail, formatter, evaluator)));
            ocs.setAtiva(true);

            ocsService.salvarOuAtualizar(ocs);
            processados++;
        }
        return processados;
    }

    private int processarAbaEmpenhos(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        int cabecalhoIdx = localizarLinhaCabecalho(sheet, formatter, evaluator, "NOME", "EMPENHO");
        if (cabecalhoIdx < 0) {
            cabecalhoIdx = localizarLinhaCabecalho(sheet, formatter, evaluator, "NOME", "VALOR");
        }
        if (cabecalhoIdx < 0) {
            return 0;
        }

        Map<String, Integer> colunas = mapearColunas(sheet.getRow(cabecalhoIdx), formatter, evaluator);
        Integer colMes = encontrarColuna(colunas, "MES", "MÊS", "MES REFERENCIA", "MÊS REFERÊNCIA", "REFERENCIA");
        Integer colTesouraria = encontrarColuna(colunas, "TESOURARIA");
        Integer colEmpenhada = encontrarColuna(colunas, "EMPENHADA", "STATUS");
        Integer colNome = encontrarColuna(colunas, "NOME", "OCS", "NOME OCS");
        Integer colCnpj = encontrarColuna(colunas, "CNPJ");
        Integer colGuia = encontrarColuna(colunas, "GUIA");
        Integer colPi = encontrarColuna(colunas, "PI", "PLANO INTERNO");
        Integer colMapa = encontrarColuna(colunas, "MAPA");
        Integer colValorUnit = encontrarColuna(colunas, "VALOR", "VALOR UNITARIO", "VALOR UNITÁRIO");
        Integer colValorTotal = encontrarColuna(colunas, "VALOR T", "VALOR TOTAL", "TOTAL");
        Integer colNrEmpenho = encontrarColuna(colunas, "NR EMPENHO", "N° EMPENHO", "Nº EMPENHO", "NUMERO EMPENHO", "EMPENHO");
        Integer colNup = encontrarColuna(colunas, "NUP", "NUP PROCESSO", "PROCESSO");
        Integer colNfs = encontrarColuna(colunas, "NFS", "NF", "NUMERO NFS", "NÚMERO NFS", "NOTAS FISCAIS");
        Integer colOb = encontrarColuna(colunas, "OB", "ORDEM BANCARIA", "ORDEM BANCÁRIA");

        String mesAtual = "SEM MES";
        int processados = 0;
        Map<String, Integer> contadorOcorrencias = new HashMap<>();

        for (int r = cabecalhoIdx + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || linhaVazia(row, formatter, evaluator)) {
                continue;
            }

            String mesLido = vazioParaNull(lerTexto(row, colMes, formatter, evaluator));
            if (mesLido != null && !mesLido.equalsIgnoreCase("SEM MES") && !mesLido.equalsIgnoreCase("SEM MÊS")) {
                mesAtual = mesLido.toUpperCase(new Locale("pt", "BR"));
            }

            String nomeOcs = vazioParaNull(lerTexto(row, colNome, formatter, evaluator));
            String nrEmpenho = vazioParaNull(lerTexto(row, colNrEmpenho, formatter, evaluator));
            BigDecimal valorUnit = lerMoeda(row, colValorUnit, formatter, evaluator);
            BigDecimal valorTot = lerMoeda(row, colValorTotal, formatter, evaluator);

            // Detecta linha separadora de mês (ex: "JANEIRO DE 2026", "FEVEREIRO DE 2026")
            if (nomeOcs != null && ehRotuloMes(nomeOcs) && valorUnit == null && valorTot == null) {
                mesAtual = nomeOcs.toUpperCase(new Locale("pt", "BR"));
                continue;
            }

            // Ignora cabeçalhos repetidos ou linhas vazias sem OCS válida
            if (nomeOcs == null
                    || nomeOcs.equals("-")
                    || nomeOcs.equals("—")
                    || nomeOcs.equalsIgnoreCase("NOME")
                    || nomeOcs.equalsIgnoreCase("NAO INFORMADO")
                    || (nrEmpenho != null && nrEmpenho.equalsIgnoreCase("NR EMPENHO"))) {
                continue;
            }

            BigDecimal valorEfetivo = valorTot != null ? valorTot : (valorUnit != null ? valorUnit : BigDecimal.ZERO);

            String cnpjLimpo = apenasDigitos(lerTexto(row, colCnpj, formatter, evaluator));
            if (cnpjLimpo != null && cnpjLimpo.isBlank()) {
                cnpjLimpo = null;
            }

            String guia = vazioParaNull(lerTexto(row, colGuia, formatter, evaluator));
            String pi = vazioParaNull(lerTexto(row, colPi, formatter, evaluator));
            String mapa = vazioParaNull(lerTexto(row, colMapa, formatter, evaluator));
            String nup = vazioParaNull(lerTexto(row, colNup, formatter, evaluator));
            String nfs = vazioParaNull(lerTexto(row, colNfs, formatter, evaluator));
            String ob = vazioParaNull(lerTexto(row, colOb, formatter, evaluator));

            boolean tesouraria = interpretarBooleano(lerTexto(row, colTesouraria, formatter, evaluator));
            boolean empenhada = interpretarBooleano(lerTexto(row, colEmpenhada, formatter, evaluator))
                    || (nrEmpenho != null
                    && !nrEmpenho.equalsIgnoreCase("NAO")
                    && !nrEmpenho.equalsIgnoreCase("NÃO")
                    && !nrEmpenho.equalsIgnoreCase("PENDENTE"));
            boolean possuiOb = ob != null && !ob.equalsIgnoreCase("NAO") && !ob.equalsIgnoreCase("NÃO") && !ob.equals("-");

            Integer ano = extrairAno(mesAtual);

            // Chave única idempotente independente do cabeçalho de mês, com desambiguação para lançamentos idênticos no mesmo lote
            String assinaturaBase = String.join("|",
                    nomeOcs.toUpperCase(Locale.ROOT),
                    nrEmpenho != null ? nrEmpenho.toUpperCase(Locale.ROOT) : "",
                    nup != null ? nup.toUpperCase(Locale.ROOT) : "",
                    mapa != null ? mapa.toUpperCase(Locale.ROOT) : "",
                    guia != null ? guia.toUpperCase(Locale.ROOT) : "",
                    valorEfetivo.setScale(2, RoundingMode.HALF_UP).toPlainString()
            );
            int seq = contadorOcorrencias.merge(assinaturaBase, 1, Integer::sum);
            String chaveUnica = sha256(assinaturaBase + "|#" + seq);

            EmpenhoEntity empenho = new EmpenhoEntity();
            empenho.setChaveUnica(chaveUnica);
            empenho.setMesReferencia(mesAtual);
            empenho.setNumeroEmpenho(nrEmpenho);
            empenho.setAno(ano);
            empenho.setTesouraria(tesouraria);
            empenho.setEmpenhada(empenhada);
            empenho.setNomeOcs(nomeOcs);
            empenho.setCnpj(cnpjLimpo);
            empenho.setGuia(guia);
            empenho.setPlanoInterno(pi);
            empenho.setMapa(mapa);
            empenho.setValorUnitario(valorUnit);
            empenho.setValorTotal(valorTot);
            empenho.setValor(valorEfetivo);
            empenho.setNupProcesso(nup);
            empenho.setNumeroNfs(nfs);
            empenho.setOrdemBancaria(ob);
            empenho.setPossuiOrdemBancaria(possuiOb);

            if (cnpjLimpo != null) {
                fornecedorRepository.findByCnpj(cnpjLimpo).ifPresent(empenho::setFornecedor);
            }

            empenhoService.salvarOuAtualizarPorChaveUnica(empenho);
            processados++;
        }

        return processados;
    }

    private boolean ehRotuloMes(String texto) {
        String t = texto.trim().toUpperCase(new Locale("pt", "BR"));
        return t.matches("^(JANEIRO|FEVEREIRO|MARÇO|MARCO|ABRIL|MAIO|JUNHO|JULHO|AGOSTO|SETEMBRO|OUTUBRO|NOVEMBRO|DEZEMBRO)(\\s*(DE|/|-)?\\s*\\d{2,4})?$")
                || t.matches("^\\d{1,2}/\\d{4}$");
    }

    private int localizarLinhaCabecalho(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator, String... termos) {
        int limite = Math.min(sheet.getLastRowNum(), 15);
        for (int r = 0; r <= limite; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            String linhaTexto = linhaParaTextoMaiusculo(row, formatter, evaluator);
            int coincidencias = 0;
            for (String termo : termos) {
                if (linhaTexto.contains(termo.toUpperCase(Locale.ROOT))) {
                    coincidencias++;
                }
            }
            if (coincidencias >= Math.min(2, termos.length)) {
                return r;
            }
        }
        return -1;
    }

    private Map<String, Integer> mapearColunas(Row headerRow, DataFormatter formatter, FormulaEvaluator evaluator) {
        Map<String, Integer> map = new HashMap<>();
        if (headerRow == null) return map;
        for (int c = 0; c < headerRow.getLastCellNum(); c++) {
            String valor = lerTexto(headerRow, c, formatter, evaluator);
            if (valor != null && !valor.isBlank()) {
                String normalizado = normalizarCabecalho(valor);
                map.putIfAbsent(normalizado, c);
            }
        }
        return map;
    }

    private Integer encontrarColuna(Map<String, Integer> colunas, String... candidatos) {
        for (String cand : candidatos) {
            String norm = normalizarCabecalho(cand);
            if (colunas.containsKey(norm)) {
                return colunas.get(norm);
            }
        }
        for (String cand : candidatos) {
            String norm = normalizarCabecalho(cand);
            for (Map.Entry<String, Integer> entry : colunas.entrySet()) {
                if (entry.getKey().contains(norm) || norm.contains(entry.getKey())) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    private String normalizarCabecalho(String texto) {
        return texto.trim().toUpperCase(new Locale("pt", "BR"))
                .replaceAll("\\s+", " ");
    }

    private String linhaParaTextoMaiusculo(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < row.getLastCellNum(); c++) {
            String val = lerTexto(row, c, formatter, evaluator);
            if (val != null) {
                sb.append(val.toUpperCase(new Locale("pt", "BR"))).append(" ");
            }
        }
        return sb.toString();
    }

    private boolean linhaVazia(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        for (int c = 0; c < row.getLastCellNum(); c++) {
            String val = lerTexto(row, c, formatter, evaluator);
            if (val != null && !val.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private String lerTexto(Row row, Integer colIndex, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null || colIndex == null || colIndex < 0) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;

        try {
            String texto = formatter.formatCellValue(cell, evaluator);
            return texto != null ? texto.trim() : null;
        } catch (Exception ex) {
            if (cell.getCellType() == CellType.FORMULA) {
                try {
                    CellType cachedType = cell.getCachedFormulaResultType();
                    if (cachedType == CellType.STRING) {
                        String val = cell.getStringCellValue();
                        return val != null ? val.trim() : null;
                    }
                    if (cachedType == CellType.NUMERIC) {
                        if (DateUtil.isCellDateFormatted(cell)) {
                            return formatter.formatCellValue(cell);
                        }
                        return String.valueOf(cell.getNumericCellValue());
                    }
                    if (cachedType == CellType.BOOLEAN) {
                        return String.valueOf(cell.getBooleanCellValue());
                    }
                } catch (Exception ignored) {
                }
            }
            return null;
        }
    }

    private BigDecimal lerMoeda(Row row, Integer colIndex, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null || colIndex == null || colIndex < 0) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;

        try {
            CellValue avaliado = evaluator.evaluate(cell);
            if (avaliado != null && avaliado.getCellType() == CellType.NUMERIC) {
                return BigDecimal.valueOf(avaliado.getNumberValue()).setScale(2, RoundingMode.HALF_UP);
            }
        } catch (Exception ignored) {
        }

        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue()).setScale(2, RoundingMode.HALF_UP);
        }

        String raw = lerTexto(row, colIndex, formatter, evaluator);
        if (raw == null || raw.isBlank() || raw.equals("-")) return null;

        String limpo = raw.replace("R$", "")
                .replace("\u00A0", "")
                .replace(" ", "")
                .trim();

        if (limpo.contains(",") && limpo.contains(".")) {
            limpo = limpo.replace(".", "").replace(",", ".");
        } else if (limpo.contains(",")) {
            limpo = limpo.replace(",", ".");
        }

        try {
            return new BigDecimal(limpo).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private LocalDate lerData(Row row, Integer colIndex, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null || colIndex == null || colIndex < 0) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;

        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            Date date = cell.getDateCellValue();
            return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }

        String texto = lerTexto(row, colIndex, formatter, evaluator);
        if (texto == null || texto.isBlank()) return null;

        String[] partes = texto.split("/");
        if (partes.length == 3) {
            try {
                int dia = Integer.parseInt(partes[0].trim());
                int mes = Integer.parseInt(partes[1].trim());
                int ano = Integer.parseInt(partes[2].trim());
                if (ano < 100) ano += 2000;
                return LocalDate.of(ano, mes, dia);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private boolean interpretarBooleano(String texto) {
        if (texto == null || texto.isBlank()) return false;
        String v = texto.trim().toUpperCase(Locale.ROOT);
        return v.equals("SIM") || v.equals("S") || v.equals("TRUE") || v.equals("1") || v.equals("X");
    }

    private Integer extrairAno(String mesReferencia) {
        if (mesReferencia == null) return null;
        var matcher = java.util.regex.Pattern.compile("(20\\d{2})").matcher(mesReferencia);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return null;
    }

    private String apenasDigitos(String texto) {
        if (texto == null) return null;
        return texto.replaceAll("\\D", "");
    }

    private String vazioParaNull(String texto) {
        if (texto == null || texto.isBlank()) return null;
        return texto.trim();
    }

    private String sha256(String valor) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(valor.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(valor.hashCode());
        }
    }
}