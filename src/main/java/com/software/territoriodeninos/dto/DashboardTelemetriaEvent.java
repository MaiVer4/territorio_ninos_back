package com.software.territoriodeninos.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Evento WebSocket resumido sin PII para telemetría de ocupación en Dashboard / POS")
public record DashboardTelemetriaEvent(
        String tipo,
        Long atraccionId,
        Integer ninosActivos,
        Integer ocupacionActiva,
        Integer capacidadMaxima,
        String operarioNombre,
        String estadoAtraccion,
        String mensaje,
        LocalDateTime timestamp
) {
    /**
     * Construye una vista resumida libre de PII de menores o acudientes a partir de un evento de operación.
     */
    public static DashboardTelemetriaEvent fromOperacionEvent(OperacionWebSocketEvent evento) {
        ColaAtraccionResponseDTO cola = evento.colaActualizada();
        Integer ocupacion = cola != null ? cola.ocupacionActiva() : null;
        Integer capacidad = cola != null ? cola.capacidadMaxima() : null;
        String operario = null;
        if (evento.sesion() != null && evento.sesion().operarioNombre() != null) {
            operario = evento.sesion().operarioNombre();
        } else if (cola != null && cola.sesionesActivas() != null && !cola.sesionesActivas().isEmpty()) {
            operario = cola.sesionesActivas().get(0).operarioNombre();
        }
        return new DashboardTelemetriaEvent(
                evento.tipo(),
                evento.atraccionId(),
                ocupacion,
                ocupacion,
                capacidad,
                operario,
                evento.estadoAtraccion(),
                evento.mensaje(),
                evento.timestamp() != null ? evento.timestamp() : LocalDateTime.now()
        );
    }
}
