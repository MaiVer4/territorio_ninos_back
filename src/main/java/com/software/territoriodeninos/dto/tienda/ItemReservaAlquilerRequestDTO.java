package com.software.territoriodeninos.dto.tienda;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ItemReservaAlquilerRequestDTO(
    @NotNull(message = "El paquete de alquiler es obligatorio")
    Long paqueteId,

    @NotNull(message = "La cantidad es obligatoria")
    @Min(value = 1, message = "La cantidad mínima es 1")
    @Max(value = 5, message = "La cantidad máxima por paquete es 5")
    Integer cantidad
) {
}
