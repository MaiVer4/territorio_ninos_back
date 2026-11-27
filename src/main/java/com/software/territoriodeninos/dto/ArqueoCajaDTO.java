package com.software.territoriodeninos.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "DTO para registro de arqueo parcial o intermedio de caja")
public record ArqueoCajaDTO(
    @DecimalMin(value = "0.0", message = "El monto recontado no puede ser negativo")
    @Digits(integer = 10, fraction = 2, message = "El monto recontado supera el máximo permitido de dígitos")
    @JsonAlias({"monto", "montoRecontado", "monto_recontado", "montoFisico", "totalFisico"})
    BigDecimal montoEfectivoRecontado,

    @Size(max = 500, message = "Las observaciones no pueden exceder 500 caracteres")
    @JsonAlias({"justificacion", "notas"})
    String observaciones
) {}
