package GestaoFuSEx.service;

import GestaoFuSEx.entity.OcsEntity;
import GestaoFuSEx.repository.OcsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class OcsService {

    private final OcsRepository repository;

    public OcsService(OcsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<OcsEntity> listarTodos() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public OcsEntity buscarPorId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("OCS não encontrada"));
    }

    @Transactional
    public OcsEntity salvar(OcsEntity ocs) {
        return repository.save(ocs);
    }

    @Transactional
    public OcsEntity atualizar(Long id, OcsEntity dados) {

        OcsEntity ocs = buscarPorId(id);

        ocs.setNumeroOcs(dados.getNumeroOcs());
        ocs.setNome(dados.getNome());
        ocs.setCnpj(dados.getCnpj());
        ocs.setNup(dados.getNup());
        ocs.setTipo(dados.getTipo());
        ocs.setEspecialidade(dados.getEspecialidade());
        ocs.setCodigoCredenciamento(dados.getCodigoCredenciamento());
        ocs.setFiscal(dados.getFiscal());
        ocs.setFiscalSubstituto(dados.getFiscalSubstituto());
        ocs.setInicioVigencia(dados.getInicioVigencia());
        ocs.setFimVigencia(dados.getFimVigencia());
        ocs.setEndereco(dados.getEndereco());
        ocs.setCidade(dados.getCidade());
        ocs.setUf(dados.getUf());
        ocs.setTelefone(dados.getTelefone());
        ocs.setEmail(dados.getEmail());
        ocs.setAtiva(dados.getAtiva());

        return repository.save(ocs);
    }

    @Transactional
    public void deletar(Long id) {
        repository.deleteById(id);
    }

    @Transactional
    public OcsEntity salvarOuAtualizar(OcsEntity dados) {
        Optional<OcsEntity> existenteOpt = Optional.empty();

        if (dados.getNumeroOcs() != null && !dados.getNumeroOcs().isBlank()) {
            existenteOpt = repository.findByNumeroOcs(dados.getNumeroOcs());
        }
        if (existenteOpt.isEmpty() && dados.getCnpj() != null && !dados.getCnpj().isBlank()) {
            existenteOpt = repository.findByCnpj(dados.getCnpj());
        }
        if (existenteOpt.isEmpty() && dados.getNome() != null && !dados.getNome().isBlank()) {
            existenteOpt = repository.findFirstByNomeIgnoreCase(dados.getNome());
        }

        return existenteOpt.map(existente -> {
            if (dados.getNumeroOcs() != null) existente.setNumeroOcs(dados.getNumeroOcs());
            if (dados.getNome() != null && !dados.getNome().isBlank()) existente.setNome(dados.getNome());
            if (dados.getCnpj() != null && !dados.getCnpj().isBlank()) existente.setCnpj(dados.getCnpj());
            if (dados.getNup() != null) existente.setNup(dados.getNup());
            if (dados.getTipo() != null) existente.setTipo(dados.getTipo());
            if (dados.getEspecialidade() != null) existente.setEspecialidade(dados.getEspecialidade());
            if (dados.getCodigoCredenciamento() != null) existente.setCodigoCredenciamento(dados.getCodigoCredenciamento());
            if (dados.getFiscal() != null) existente.setFiscal(dados.getFiscal());
            if (dados.getFiscalSubstituto() != null) existente.setFiscalSubstituto(dados.getFiscalSubstituto());
            if (dados.getInicioVigencia() != null) existente.setInicioVigencia(dados.getInicioVigencia());
            if (dados.getFimVigencia() != null) existente.setFimVigencia(dados.getFimVigencia());
            if (dados.getEndereco() != null) existente.setEndereco(dados.getEndereco());
            if (dados.getCidade() != null) existente.setCidade(dados.getCidade());
            if (dados.getUf() != null) existente.setUf(dados.getUf());
            if (dados.getTelefone() != null) existente.setTelefone(dados.getTelefone());
            if (dados.getEmail() != null) existente.setEmail(dados.getEmail());
            if (dados.getAtiva() != null) existente.setAtiva(dados.getAtiva());
            return repository.save(existente);
        }).orElseGet(() -> repository.save(dados));
    }
}