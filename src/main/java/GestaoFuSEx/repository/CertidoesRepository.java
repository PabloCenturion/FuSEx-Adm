package GestaoFuSEx.repository;

import GestaoFuSEx.entity.CategoriaCertidao;
import GestaoFuSEx.entity.CertidoesEntity;
import GestaoFuSEx.entity.SituacaoCertidao;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CertidoesRepository extends JpaRepository<CertidoesEntity, Long> {

    List<CertidoesEntity> findByNumeroNe(String numeroNe);

    List<CertidoesEntity> findByCnpjOrderByDataEmissaoDesc(String cnpj);

    List<CertidoesEntity> findByCnpjAndCategoriaOrderByDataEmissaoDesc(String cnpj, CategoriaCertidao categoria);

    List<CertidoesEntity> findByNumeroNeAndCategoria(String numeroNe, CategoriaCertidao categoria);

    List<CertidoesEntity> findBySituacao(SituacaoCertidao situacao);
}