package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.util.EstadoVenta;

import java.math.BigDecimal;

/**
 * Respuesta mínima de confirmación para webhooks de pasarela (sin PII ni códigos QR).
 */
public record WebhookPagoTiendaResponseDTO(
        String codigoOrden,
        EstadoVenta estadoVenta,
        int cantidadTicketsEmitidos,
        boolean procesado,
        BigDecimal montoTotal
) {}
