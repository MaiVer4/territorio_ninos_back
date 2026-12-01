package com.software.territoriodeninos.dto.tienda;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WebhookPagoTiendaRequestDTO(
    @NotBlank(message = "El código de orden es obligatorio")
    String codigoOrden,

    @NotBlank(message = "El estado de pago es obligatorio")
    String estado,

    String referenciaPasarela,

    BigDecimal monto,

    Long timestamp
) {
    public WebhookPagoTiendaRequestDTO(String codigoOrden, String estado, String referenciaPasarela) {
        this(codigoOrden, estado, referenciaPasarela, null, null);
    }
}
