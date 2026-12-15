package GestaoFuSEx.controller;

import GestaoFuSEx.entity.CategoriaCertidao;
import GestaoFuSEx.entity.CertidoesEntity;
import GestaoFuSEx.repository.CertidoesRepository;
import GestaoFuSEx.service.CertidoesService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

@RestController
@RequestMapping("/api/certidoes")
@RequiredArgsConstructor
public class CertidoesController {

    private final CertidoesService certidoesService;
    private final CertidoesRepository certidoesRepository;

    @PostMapping("/tcu")
    public ResponseEntity<CertidoesEntity> emitirConsolidadaTcu(
            @RequestParam String cnpj,
            @RequestParam(required = false) String numeroNe) {
        CertidoesEntity emitida = certidoesService.consultarESalvarTcu(cnpj, numeroNe);
        return ResponseEntity.status(HttpStatus.CREATED).body(emitida);
    }

    @GetMapping
    public ResponseEntity<List<CertidoesEntity>> listarCertidoes(
            @RequestParam(required = false) String cnpj,
            @RequestParam(required = false) String numeroNe,
            @RequestParam(required = false) CategoriaCertidao categoria) {

        if (cnpj != null && !cnpj.isBlank() && categoria != null) {
            String cnpjLimpo = cnpj.replaceAll("\\D", "");
            return ResponseEntity.ok(certidoesRepository.findByCnpjAndCategoriaOrderByDataEmissaoDesc(cnpjLimpo, categoria));
        }
        if (cnpj != null && !cnpj.isBlank()) {
            String cnpjLimpo = cnpj.replaceAll("\\D", "");
            return ResponseEntity.ok(certidoesRepository.findByCnpjOrderByDataEmissaoDesc(cnpjLimpo));
        }
        if (numeroNe != null && !numeroNe.isBlank() && categoria != null) {
            return ResponseEntity.ok(certidoesRepository.findByNumeroNeAndCategoria(numeroNe.trim(), categoria));
        }
        if (numeroNe != null && !numeroNe.isBlank()) {
            return ResponseEntity.ok(certidoesRepository.findByNumeroNe(numeroNe.trim()));
        }
        return ResponseEntity.ok(certidoesRepository.findAll());
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> visualizarPdf(@PathVariable Long id) {
        CertidoesEntity certidao = certidoesRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Certidão não encontrada."));

        if (certidao.getCaminhoArquivoPdf() == null || certidao.getCaminhoArquivoPdf().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Arquivo PDF não disponível para esta certidão.");
        }

        try {
            Path arquivo = Paths.get(certidao.getCaminhoArquivoPdf());
            if (!Files.exists(arquivo)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Arquivo PDF não encontrado no disco.");
            }

            byte[] conteudo = Files.readAllBytes(arquivo);
            String nomeArquivo = arquivo.getFileName().toString();

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + nomeArquivo + "\"")
                    .body(conteudo);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Erro ao ler o arquivo PDF.");
        }
    }
}