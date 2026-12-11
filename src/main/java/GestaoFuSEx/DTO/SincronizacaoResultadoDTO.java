package GestaoFuSEx.DTO;

public record SincronizacaoResultadoDTO(
        int ocsProcessadas,
        int empenhosProcessados,
        String mensagem
) {}