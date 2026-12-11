package GestaoFuSEx.DTO;

import java.math.BigDecimal;
import java.util.List;

public record DashboardResumoDTO(
        BigDecimal totalEmpenhadoOcs,
        BigDecimal totalComOrdemBancaria,
        BigDecimal totalSemOrdemBancaria,
        long quantidadeLancamentosComOb,
        long quantidadeLancamentosSemOb,
        long totalOcsCadastradas,
        long totalFornecedores,
        List<MesResumoDTO> porMes
) {}