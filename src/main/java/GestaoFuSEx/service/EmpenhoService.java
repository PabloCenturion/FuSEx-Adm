package GestaoFuSEx.service;

import GestaoFuSEx.entity.EmpenhoEntity;
import GestaoFuSEx.repository.EmpenhoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EmpenhoService {

    private final EmpenhoRepository empenhoRepository;

    public EmpenhoService(EmpenhoRepository empenhoRepository) {
        this.empenhoRepository = empenhoRepository;
    }

    @Transactional(readOnly = true)
    public List<EmpenhoEntity> listarTodos() {
        return empenhoRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<EmpenhoEntity> listarPorMes(String mesReferencia) {
        return empenhoRepository.findByMesReferenciaOrderByNomeOcsAsc(mesReferencia);
    }

    @Transactional(readOnly = true)
    public EmpenhoEntity buscarPorId(Long id) {
        return empenhoRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Empenho não encontrado"));
    }

    @Transactional
    public EmpenhoEntity salvar(EmpenhoEntity empenho) {
        return empenhoRepository.save(empenho);
    }

    @Transactional
    public void excluir(Long id) {
        empenhoRepository.deleteById(id);
    }

    @Transactional
    public EmpenhoEntity salvarOuAtualizarPorChaveUnica(EmpenhoEntity dados) {
        if (dados.getChaveUnica() == null || dados.getChaveUnica().isBlank()) {
            return empenhoRepository.save(dados);
        }

        return empenhoRepository.findByChaveUnica(dados.getChaveUnica())
                .map(existente -> {
                    existente.setMesReferencia(dados.getMesReferencia());
                    existente.setNumeroEmpenho(dados.getNumeroEmpenho());
                    existente.setAno(dados.getAno());
                    existente.setTesouraria(dados.isTesouraria());
                    existente.setEmpenhada(dados.isEmpenhada());
                    existente.setNomeOcs(dados.getNomeOcs());
                    existente.setCnpj(dados.getCnpj());
                    existente.setGuia(dados.getGuia());
                    existente.setPlanoInterno(dados.getPlanoInterno());
                    existente.setMapa(dados.getMapa());
                    existente.setValorUnitario(dados.getValorUnitario());
                    existente.setValorTotal(dados.getValorTotal());
                    existente.setValor(dados.getValor());
                    existente.setNupProcesso(dados.getNupProcesso());
                    existente.setNumeroNfs(dados.getNumeroNfs());
                    existente.setOrdemBancaria(dados.getOrdemBancaria());
                    existente.setPossuiOrdemBancaria(dados.isPossuiOrdemBancaria());
                    if (dados.getObjeto() != null) {
                        existente.setObjeto(dados.getObjeto());
                    }
                    if (dados.getTipo() != null) {
                        existente.setTipo(dados.getTipo());
                    }
                    if (dados.getStatus() != null) {
                        existente.setStatus(dados.getStatus());
                    }
                    if (dados.getObservacao() != null) {
                        existente.setObservacao(dados.getObservacao());
                    }
                    if (dados.getOcs() != null) {
                        existente.setOcs(dados.getOcs());
                    }
                    if (dados.getFornecedor() != null) {
                        existente.setFornecedor(dados.getFornecedor());
                    }
                    return empenhoRepository.save(existente);
                })
                .orElseGet(() -> empenhoRepository.save(dados));
    }
}