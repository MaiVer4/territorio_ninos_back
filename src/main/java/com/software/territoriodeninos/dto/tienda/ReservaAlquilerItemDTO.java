package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.entity.ReservaAlquilerItem;

import java.math.BigDecimal;

public record ReservaAlquilerItemDTO(
    Long id,
    Long paqueteId,
    String nombrePaquete,
    Integer cantidad,
    BigDecimal precioUnitario,
    BigDecimal subtotal,
    boolean bajoCotizacion
) {
    public static ReservaAlquilerItemDTO fromEntity(ReservaAlquilerItem item) {
        return new ReservaAlquilerItemDTO(
                item.getId(),
                item.getPaquete() != null ? item.getPaquete().getId() : null,
                item.getNombrePaquete(),
                item.getCantidad(),
                item.getPrecioUnitario(),
                item.getSubtotal(),
                Boolean.TRUE.equals(item.getBajoCotizacion())
        );
    }
}
