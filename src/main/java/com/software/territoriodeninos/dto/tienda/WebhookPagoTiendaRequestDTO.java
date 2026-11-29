package com.software.territoriodeninos.dto.tienda;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WebhookPagoTiendaRequestDTO(
    @NotBlank(message = "El código de orden es obligatorio")
    String codigoOrden,

    @NotBlank(message = "El estado de pago es obligatorio")
    String estado,

    String referenciaPasarela
) {}
