package GestaoFuSEx.controller;

import GestaoFuSEx.DTO.SincronizacaoResultadoDTO;
import GestaoFuSEx.service.PlanilhaSincronizacaoService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/planilha")
public class PlanilhaSincronizacaoController {

    private final PlanilhaSincronizacaoService sincronizacaoService;

    public PlanilhaSincronizacaoController(PlanilhaSincronizacaoService sincronizacaoService) {
        this.sincronizacaoService = sincronizacaoService;
    }

    @PostMapping(value = "/sincronizar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SincronizacaoResultadoDTO> sincronizar(
            @RequestParam("arquivo") MultipartFile arquivo
    ) {
        SincronizacaoResultadoDTO resultado = sincronizacaoService.sincronizarPlanilha(arquivo);
        return ResponseEntity.ok(resultado);
    }

    @PostMapping("/sincronizar-google")
    public ResponseEntity<SincronizacaoResultadoDTO> sincronizarGoogle(
            @RequestParam(value = "url", required = false) String url
    ) {
        SincronizacaoResultadoDTO resultado = sincronizacaoService.sincronizarPorUrl(url);
        return ResponseEntity.ok(resultado);
    }
}