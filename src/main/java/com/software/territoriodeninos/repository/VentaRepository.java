package com.software.territoriodeninos.repository;

import com.software.territoriodeninos.entity.Venta;
import com.software.territoriodeninos.util.EstadoVenta;
import com.software.territoriodeninos.util.MetodoPago;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface VentaRepository extends JpaRepository<Venta, Long> {

    @Override
    @EntityGraph(attributePaths = {"cliente", "turnoCaja", "detalles", "detalles.atraccion", "detalles.menor"})
    Optional<Venta> findById(Long id);

    @EntityGraph(attributePaths = {"cliente", "turnoCaja", "detalles", "detalles.atraccion", "detalles.menor"})
    Optional<Venta> findByCodigoOrden(String codigoOrden);

    @EntityGraph(attributePaths = {"cliente", "detalles", "detalles.atraccion", "detalles.menor"})
    Optional<Venta> findByIdempotencyKey(String idempotencyKey);

    boolean existsByCodigoOrden(String codigoOrden);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Venta v SET v.estadoVenta = com.software.territoriodeninos.util.EstadoVenta.PAGADO, v.congelada = true, v.montoRecibido = v.montoTotal WHERE v.id = :id AND v.estadoVenta = com.software.territoriodeninos.util.EstadoVenta.PENDIENTE AND v.congelada = false")
    int confirmarPagoPendiente(@Param("id") Long id);

    /**
     * Consulta el histórico de ventas de un turno de caja específico ordenado de la más reciente a la más antigua.
     */
    @EntityGraph(attributePaths = {"cliente", "turnoCaja", "detalles", "detalles.atraccion", "detalles.menor"})
    List<Venta> findByTurnoCajaIdOrderByFechaVentaDesc(Long turnoCajaId);

/**
     * Calcula la suma total de ventas para un turno de caja según estado y método de pago.
     */
    @Query("SELECT COALESCE(SUM(v.montoTotal), 0) FROM Venta v " +
           "WHERE v.turnoCaja.id = :turnoCajaId AND v.metodoPago = :metodoPago AND v.estadoVenta = :estadoVenta")
    BigDecimal sumMontoTotalByTurnoCajaAndMetodoPagoAndEstado(
            @Param("turnoCajaId") Long turnoCajaId,
            @Param("metodoPago") MetodoPago metodoPago,
            @Param("estadoVenta") EstadoVenta estadoVenta
    );

    /**
     * Calcula ventas totales agrupadas por método de pago dentro de un rango temporal (HU-40.03).
     */
    @Query("""
        SELECT v.metodoPago, COALESCE(SUM(v.montoTotal), 0)
        FROM Venta v
        WHERE v.estadoVenta IN (com.software.territoriodeninos.util.EstadoVenta.PAGADO, com.software.territoriodeninos.util.EstadoVenta.COMPLETADA)
          AND v.fechaVenta >= :inicio AND v.fechaVenta <= :fin
        GROUP BY v.metodoPago
    """)
    List<Object[]> sumVentasPorMetodoPago(
            @Param("inicio") LocalDateTime inicio,
            @Param("fin") LocalDateTime fin
    );

    /**
     * Agrega monto total y cantidad de ventas válidas por turno y método de pago evitando traer entidades completas.
     */
    @Query("""
        SELECT v.turnoCaja.id, v.metodoPago, COALESCE(SUM(v.montoTotal), 0), COUNT(v)
        FROM Venta v
        WHERE v.turnoCaja.id IN :turnoIds
          AND v.estadoVenta IN (com.software.territoriodeninos.util.EstadoVenta.PAGADO, com.software.territoriodeninos.util.EstadoVenta.COMPLETADA)
        GROUP BY v.turnoCaja.id, v.metodoPago
    """)
    List<Object[]> sumarVentasValidasPorTurnos(@Param("turnoIds") Collection<Long> turnoIds);

    /**
     * Agrega ingresos y afluencia por día calendario (año, mes, día) en SQL dentro del rango indicado.
     */
    @Query("""
        SELECT EXTRACT(YEAR FROM v.fechaVenta), EXTRACT(MONTH FROM v.fechaVenta), EXTRACT(DAY FROM v.fechaVenta),
               COALESCE(SUM(v.montoTotal), 0), COUNT(v)
        FROM Venta v
        WHERE v.estadoVenta IN (com.software.territoriodeninos.util.EstadoVenta.PAGADO, com.software.territoriodeninos.util.EstadoVenta.COMPLETADA)
          AND v.fechaVenta >= :inicio AND v.fechaVenta <= :fin
        GROUP BY EXTRACT(YEAR FROM v.fechaVenta), EXTRACT(MONTH FROM v.fechaVenta), EXTRACT(DAY FROM v.fechaVenta)
    """)
    List<Object[]> sumVentasDiariasPorRango(
            @Param("inicio") LocalDateTime inicio,
            @Param("fin") LocalDateTime fin
    );

    /**
     * Agrega ingresos y afluencia por hora del día en SQL dentro del rango indicado.
     */
    @Query("""
        SELECT EXTRACT(HOUR FROM v.fechaVenta), COALESCE(SUM(v.montoTotal), 0), COUNT(v)
        FROM Venta v
        WHERE v.estadoVenta IN (com.software.territoriodeninos.util.EstadoVenta.PAGADO, com.software.territoriodeninos.util.EstadoVenta.COMPLETADA)
          AND v.fechaVenta >= :inicio AND v.fechaVenta <= :fin
        GROUP BY EXTRACT(HOUR FROM v.fechaVenta)
    """)
    List<Object[]> sumVentasPorHoraEnRango(
            @Param("inicio") LocalDateTime inicio,
            @Param("fin") LocalDateTime fin
    );
}
