package GestaoFuSEx.repository;

import GestaoFuSEx.entity.OcsEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OcsRepository extends JpaRepository<OcsEntity, Long> {

    Optional<OcsEntity> findByNumeroOcs(String numeroOcs);

    Optional<OcsEntity> findByCnpj(String cnpj);

    Optional<OcsEntity> findFirstByNomeIgnoreCase(String nome);

    List<OcsEntity> findAllByOrderByNumeroOcsAsc();
}