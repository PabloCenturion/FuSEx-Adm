package GestaoFuSEx.DTO;

import java.math.BigDecimal;

public record MesResumoDTO(
        String mesReferencia,
        BigDecimal totalValor,
        long quantidadeLancamentos
) {}