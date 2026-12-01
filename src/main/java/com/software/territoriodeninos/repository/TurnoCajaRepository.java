package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.TurnoCaja;
import com.software.territoriodeninos.util.EstadoTurnoCaja;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TurnoCajaRepository extends JpaRepository<TurnoCaja, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TurnoCaja t WHERE t.id = :id")
    Optional<TurnoCaja> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TurnoCaja t WHERE t.usuarioId = :usuarioId AND t.estado = com.software.territoriodeninos.util.EstadoTurnoCaja.ABIERTO ORDER BY t.fechaApertura DESC")
    List<TurnoCaja> findTurnosAbiertosPorUsuarioForUpdate(@Param("usuarioId") Long usuarioId);

    @Modifying(clearAutomatically = false, flushAutomatically = true)
    @Query("UPDATE TurnoCaja t SET t.ventasEfectivoSistema = COALESCE(t.ventasEfectivoSistema, 0) + :monto, t.version = COALESCE(t.version, 0) + 1 WHERE t.id = :turnoId AND t.estado = com.software.territoriodeninos.util.EstadoTurnoCaja.ABIERTO")
    int acumularEfectivoSiAbierto(@Param("turnoId") Long turnoId, @Param("monto") BigDecimal monto);

    List<TurnoCaja> findByFechaAperturaGreaterThanEqualAndFechaAperturaLessThanOrderByFechaAperturaDesc(
            LocalDateTime inicio,
            LocalDateTime finExclusivo
    );

    List<TurnoCaja> findByUsuarioIdAndFechaAperturaGreaterThanEqualAndFechaAperturaLessThanOrderByFechaAperturaDesc(
            Long usuarioId,
            LocalDateTime inicio,
            LocalDateTime finExclusivo
    );

    /**
     * Consulta turnos de caja en un rango de fechas de apertura ordenados descendentemente.
     *
     * @param inicio Fecha/hora inicial del rango
     * @param fin Fecha/hora final del rango
     * @return Lista de turnos en el rango
     */
    List<TurnoCaja> findByFechaAperturaBetweenOrderByFechaAperturaDesc(LocalDateTime inicio, LocalDateTime fin);

    /**
     * Consulta todos los turnos ordenados descendentemente por fecha de apertura.
     *
     * @return Lista de todos los turnos
     */
    List<TurnoCaja> findAllByOrderByFechaAperturaDesc();

    /**
     * Identifica el turno más reciente de un cajero para un estado determinado,
     * ordenado descendentemente por fecha de apertura.
     *
     * @param usuarioId ID del cajero/usuario
     * @param estado Estado del turno (ej. ABIERTO o CERRADO)
     * @return El turno más reciente coincidente o Optional.empty()
     */
    Optional<TurnoCaja> findFirstByUsuarioIdAndEstadoOrderByFechaAperturaDesc(
            Long usuarioId,
            EstadoTurnoCaja estado
    );

    /**
     * Determina si existe algún registro de turno de caja asociado al usuario.
     *
     * @param usuarioId ID del usuario
     * @return true si tiene turnos de caja registrados
     */
    boolean existsByUsuarioId(Long usuarioId);

    /**
     * Consulta el histórico de turnos de un cajero específico ordenado descendentemente.
     */
    List<TurnoCaja> findByUsuarioIdOrderByFechaAperturaDesc(Long usuarioId);

/**
     * Consulta turnos cerrados filtrando por rango de fechas y opcionalmente cajero (HU-36.01).
     */
    @org.springframework.data.jpa.repository.Query("""
        SELECT t FROM TurnoCaja t
        WHERE t.estado = com.software.territoriodeninos.util.EstadoTurnoCaja.CERRADO
          AND t.fechaApertura >= :inicio
          AND t.fechaApertura <= :fin
          AND (:usuarioId IS NULL OR t.usuarioId = :usuarioId)
        ORDER BY t.fechaCierre DESC NULLS LAST, t.fechaApertura DESC
    """)
    List<TurnoCaja> findTurnosCerradosPorFiltros(
            @org.springframework.data.repository.query.Param("inicio") LocalDateTime inicio,
            @org.springframework.data.repository.query.Param("fin") LocalDateTime fin,
            @org.springframework.data.repository.query.Param("usuarioId") Long usuarioId
    );

}
