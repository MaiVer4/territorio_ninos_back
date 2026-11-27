package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.entity.PaqueteAlquiler;
import com.software.territoriodeninos.util.CategoriaAlquiler;

import java.math.BigDecimal;

public record PaqueteAlquilerDTO(
    Long id,
    String codigo,
    String nombre,
    CategoriaAlquiler categoria,
    String descripcion,
    String imagenUrl,
    BigDecimal precio,
    boolean bajoCotizacion,
    Integer horasIncluidas,
    Integer operariosIncluidos,
    boolean incluyeTransporteArmenia,
    boolean destacado,
    String etiquetaEspecial,
    Integer ordenVisual,
    boolean activo
) {
    public static PaqueteAlquilerDTO fromEntity(PaqueteAlquiler entity) {
        return new PaqueteAlquilerDTO(
                entity.getId(),
                entity.getCodigo(),
                entity.getNombre(),
                entity.getCategoria(),
                entity.getDescripcion(),
                entity.getImagenUrl(),
                entity.getPrecio(),
                Boolean.TRUE.equals(entity.getBajoCotizacion()),
                entity.getHorasIncluidas(),
                entity.getOperariosIncluidos(),
                Boolean.TRUE.equals(entity.getIncluyeTransporteArmenia()),
                Boolean.TRUE.equals(entity.getDestacado()),
                entity.getEtiquetaEspecial(),
                entity.getOrdenVisual(),
                Boolean.TRUE.equals(entity.getActivo())
        );
    }
}
