package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.AutorizacionSobreaforo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface AutorizacionSobreaforoRepository extends JpaRepository<AutorizacionSobreaforo, Long> {

    Optional<AutorizacionSobreaforo> findFirstByOperarioIdAndAtraccionIdAndUsadoFalseAndExpiraEnAfterOrderByFechaAutorizacionDesc(
            Long operarioId,
            Long atraccionId,
            LocalDateTime ahora
    );

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("UPDATE AutorizacionSobreaforo a SET a.usado = true WHERE a.id = :id AND a.usado = false AND a.expiraEn > :ahora")
    int consumirSiVigente(@Param("id") Long id, @Param("ahora") LocalDateTime ahora);
}
