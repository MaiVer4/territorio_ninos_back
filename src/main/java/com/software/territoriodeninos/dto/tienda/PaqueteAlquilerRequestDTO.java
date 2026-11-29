package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.util.CategoriaAlquiler;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record PaqueteAlquilerRequestDTO(
    @Size(max = 60, message = "El código no puede superar 60 caracteres")
    String codigo,

    @NotBlank(message = "El nombre del paquete es obligatorio")
    @Size(max = 120, message = "El nombre no puede superar 120 caracteres")
    String nombre,

    @NotNull(message = "La categoría es obligatoria")
    CategoriaAlquiler categoria,

    @Size(max = 500, message = "La descripción no puede superar 500 caracteres")
    String descripcion,

    @Size(max = 500, message = "La URL de imagen no puede superar 500 caracteres")
    String imagenUrl,

    @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
    BigDecimal precio,

    Boolean bajoCotizacion,

    @Min(value = 1, message = "Mínimo 1 hora incluida")
    @Max(value = 24, message = "Máximo 24 horas incluidas")
    Integer horasIncluidas,

    @Min(value = 0, message = "Operarios incluidos inválidos")
    @Max(value = 10, message = "Máximo 10 operarios")
    Integer operariosIncluidos,

    Boolean incluyeTransporteArmenia,
    Boolean destacado,

    @Size(max = 80, message = "La etiqueta especial no puede superar 80 caracteres")
    String etiquetaEspecial,

    Integer ordenVisual,
    Boolean activo
) {
}
