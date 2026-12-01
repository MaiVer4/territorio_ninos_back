package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.SesionJuego;
import com.software.territoriodeninos.util.EstadoSesionJuego;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SesionJuegoRepository extends JpaRepository<SesionJuego, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SesionJuego s WHERE s.id = :id")
    Optional<SesionJuego> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {
        "ticket",
        "ticket.detalleVenta",
        "ticket.detalleVenta.venta",
        "ticket.detalleVenta.venta.cliente",
        "atraccion",
        "menor",
        "operario"
    })
    @Query("""
        SELECT s FROM SesionJuego s
        WHERE s.estadoSesion = com.software.territoriodeninos.util.EstadoSesionJuego.EN_CURSO
          AND s.horaFin IS NOT NULL
          AND s.horaFin <= :umbral
          AND (s.alertaPreExpiracionEnviada = false OR s.alertaExpiracionEnviada = false)
    """)
    List<SesionJuego> findEnCursoConVencimientoHasta(@Param("umbral") LocalDateTime umbral);

    @Modifying
    @Query("UPDATE SesionJuego s SET s.alertaPreExpiracionEnviada = true WHERE s.id = :id AND s.estadoSesion = com.software.territoriodeninos.util.EstadoSesionJuego.EN_CURSO AND s.alertaPreExpiracionEnviada = false")
    int marcarAlertaPreExpiracionSiEnCurso(@Param("id") Long id);

    @Modifying
    @Query("UPDATE SesionJuego s SET s.alertaExpiracionEnviada = true WHERE s.id = :id AND s.estadoSesion = com.software.territoriodeninos.util.EstadoSesionJuego.EN_CURSO AND s.alertaExpiracionEnviada = false")
    int marcarAlertaExpiracionSiEnCurso(@Param("id") Long id);

    @Query("SELECT COUNT(s) FROM SesionJuego s WHERE s.atraccion.id = :atraccionId AND s.estadoSesion IN :estados")
    int countByAtraccionIdAndEstadoSesionIn(
            @Param("atraccionId") Long atraccionId,
            @Param("estados") Collection<EstadoSesionJuego> estados
    );

    @Query("SELECT s.atraccion.id, COUNT(s) FROM SesionJuego s WHERE s.atraccion.id IN :atraccionIds AND s.estadoSesion IN :estados GROUP BY s.atraccion.id")
    List<Object[]> countActivasPorAtraccionIds(
            @Param("atraccionIds") Collection<Long> atraccionIds,
            @Param("estados") Collection<EstadoSesionJuego> estados
    );

    @EntityGraph(attributePaths = {
        "ticket",
        "ticket.detalleVenta",
        "ticket.detalleVenta.venta",
        "ticket.detalleVenta.venta.cliente",
        "atraccion",
        "menor",
        "operario"
    })
    @Query("SELECT s FROM SesionJuego s WHERE s.atraccion.id = :atraccionId AND s.estadoSesion IN :estados ORDER BY s.horaFin ASC NULLS LAST, s.horaInicio ASC")
    List<SesionJuego> findByAtraccionIdAndEstadoSesionIn(
            @Param("atraccionId") Long atraccionId,
            @Param("estados") Collection<EstadoSesionJuego> estados
    );

    @Query("SELECT s FROM SesionJuego s WHERE s.atraccion.id IN :atraccionIds AND s.estadoSesion IN :estados ORDER BY s.horaFin ASC NULLS LAST, s.horaInicio ASC")
    List<SesionJuego> findByAtraccionIdInAndEstadoSesionIn(
            @Param("atraccionIds") Collection<Long> atraccionIds,
            @Param("estados") Collection<EstadoSesionJuego> estados
    );

/**
     * Métricas agregadas de uso (conteo y duración promedio en segundos) por atracción en un periodo (HU-37.02).
     */
    @Query("""
        SELECT s.atraccion.id, COUNT(s), COALESCE(AVG(s.duracionSegundos), 0.0)
        FROM SesionJuego s
        WHERE s.horaInicio >= :inicio AND s.horaInicio <= :fin
        GROUP BY s.atraccion.id
    """)
    List<Object[]> findMetricasUsoPorAtraccion(
            @Param("inicio") java.time.LocalDateTime inicio,
            @Param("fin") java.time.LocalDateTime fin
    );

@Query("""
        SELECT EXTRACT(HOUR FROM s.horaInicio), COUNT(s)
        FROM SesionJuego s
        WHERE s.horaInicio >= :inicio AND s.horaInicio <= :fin
        GROUP BY EXTRACT(HOUR FROM s.horaInicio)
    """)
    List<Object[]> countSesionesPorHoraEnPeriodo(
            @Param("inicio") java.time.LocalDateTime inicio,
            @Param("fin") java.time.LocalDateTime fin
    );

    @Query("""
        SELECT s.atraccion.id, EXTRACT(HOUR FROM s.horaInicio), COUNT(s)
        FROM SesionJuego s
        WHERE s.horaInicio >= :inicio AND s.horaInicio <= :fin
        GROUP BY s.atraccion.id, EXTRACT(HOUR FROM s.horaInicio)
    """)
    List<Object[]> countSesionesPorAtraccionYHora(
            @Param("inicio") java.time.LocalDateTime inicio,
            @Param("fin") java.time.LocalDateTime fin
    );
}
