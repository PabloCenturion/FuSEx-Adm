package GestaoFuSEx.repository;

import GestaoFuSEx.entity.EmpenhoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpenhoRepository extends JpaRepository<EmpenhoEntity, Long> {

    Optional<EmpenhoEntity> findByChaveUnica(String chaveUnica);

    List<EmpenhoEntity> findByMesReferenciaOrderByNomeOcsAsc(String mesReferencia);

    List<EmpenhoEntity> findAllByOrderByIdDesc();

    @Query("SELECT COALESCE(SUM(e.valor), 0) FROM EmpenhoEntity e")
    BigDecimal somarTotalEmpenhado();

    @Query("SELECT COALESCE(SUM(e.valor), 0) FROM EmpenhoEntity e WHERE e.possuiOrdemBancaria = true")
    BigDecimal somarTotalComOrdemBancaria();

    @Query("SELECT COALESCE(SUM(e.valor), 0) FROM EmpenhoEntity e WHERE e.possuiOrdemBancaria = false")
    BigDecimal somarTotalSemOrdemBancaria();

    long countByPossuiOrdemBancariaTrue();

    long countByPossuiOrdemBancariaFalse();

    @Query("SELECT e.mesReferencia, COALESCE(SUM(e.valor), 0), COUNT(e) " +
            "FROM EmpenhoEntity e GROUP BY e.mesReferencia")
    List<Object[]> agruparTotaisPorMes();
}