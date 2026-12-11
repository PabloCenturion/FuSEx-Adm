package GestaoFuSEx.service;

import GestaoFuSEx.DTO.DashboardResumoDTO;
import GestaoFuSEx.DTO.MesResumoDTO;
import GestaoFuSEx.repository.EmpenhoRepository;
import GestaoFuSEx.repository.FornecedorRepository;
import GestaoFuSEx.repository.OcsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class DashboardResumoService {

    private final EmpenhoRepository empenhoRepository;
    private final OcsRepository ocsRepository;
    private final FornecedorRepository fornecedorRepository;

    public DashboardResumoService(
            EmpenhoRepository empenhoRepository,
            OcsRepository ocsRepository,
            FornecedorRepository fornecedorRepository
    ) {
        this.empenhoRepository = empenhoRepository;
        this.ocsRepository = ocsRepository;
        this.fornecedorRepository = fornecedorRepository;
    }

    @Transactional(readOnly = true)
    public DashboardResumoDTO obterResumo() {
        BigDecimal totalEmpenhado = empenhoRepository.somarTotalEmpenhado();
        BigDecimal totalComOb = empenhoRepository.somarTotalComOrdemBancaria();
        BigDecimal totalSemOb = empenhoRepository.somarTotalSemOrdemBancaria();
        long qtdComOb = empenhoRepository.countByPossuiOrdemBancariaTrue();
        long qtdSemOb = empenhoRepository.countByPossuiOrdemBancariaFalse();
        long totalOcs = ocsRepository.count();
        long totalFornecedores = fornecedorRepository.count();

        List<MesResumoDTO> porMes = empenhoRepository.agruparTotaisPorMes().stream()
                .map(row -> new MesResumoDTO(
                        (String) row[0],
                        (BigDecimal) row[1],
                        ((Number) row[2]).longValue()
                ))
                .toList();

        return new DashboardResumoDTO(
                totalEmpenhado,
                totalComOb,
                totalSemOb,
                qtdComOb,
                qtdSemOb,
                totalOcs,
                totalFornecedores,
                porMes
        );
    }
}