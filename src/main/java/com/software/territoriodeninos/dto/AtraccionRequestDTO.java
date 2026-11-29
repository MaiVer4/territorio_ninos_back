package com.software.territoriodeninos.dto;

import com.software.territoriodeninos.util.TipoAtraccion;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record AtraccionRequestDTO(
    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    String nombre,

    @Size(max = 500, message = "La descripción no puede superar 500 caracteres")
    String descripcion,

    @NotNull(message = "La tarifa por minuto es obligatoria")
    @DecimalMin(value = "0.01", message = "La tarifa debe ser mayor a 0")
    @Digits(integer = 10, fraction = 2, message = "La tarifa por minuto tiene un formato numérico inválido")
    BigDecimal tarifaMinuto,

    TipoAtraccion tipo,
    @Min(value = 1, message = "La capacidad máxima debe ser al menos 1")
    Integer capacidadMaxima,
    @Min(value = 1, message = "La duración base debe ser al menos 1 minuto")
    Integer duracionMinutosBase,
    @Min(value = 0, message = "La tolerancia no puede ser negativa")
    Integer toleranciaMinutos,
    @Min(value = 0, message = "El límite de caídas no puede ser negativo")
    Integer caidasLimite,
    @Min(value = 0, message = "La edad mínima no puede ser negativa")
    @Max(value = 17, message = "La edad mínima no puede superar 17 años")
    Integer edadMinima,
    @Min(value = 0, message = "La edad máxima no puede ser negativa")
    @Max(value = 17, message = "La edad máxima no puede superar 17 años")
    Integer edadMaxima,

    @Size(max = 500, message = "La URL de imagen no puede superar 500 caracteres")
    String imagenUrl
) {
    public AtraccionRequestDTO(String nombre, String descripcion, BigDecimal tarifaMinuto) {
        this(nombre, descripcion, tarifaMinuto, TipoAtraccion.TEMPORIZADA, 1, 15, 0, 3, null, null, null);
    }

    public AtraccionRequestDTO(String nombre, String descripcion, BigDecimal tarifaMinuto,
                               TipoAtraccion tipo, Integer capacidadMaxima, Integer duracionMinutosBase,
                               Integer toleranciaMinutos, Integer caidasLimite) {
        this(nombre, descripcion, tarifaMinuto, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, null, null, null);
    }

    public AtraccionRequestDTO(String nombre, String descripcion, BigDecimal tarifaMinuto,
                               TipoAtraccion tipo, Integer capacidadMaxima, Integer duracionMinutosBase,
                               Integer toleranciaMinutos, Integer caidasLimite,
                               Integer edadMinima, Integer edadMaxima) {
        this(nombre, descripcion, tarifaMinuto, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, edadMinima, edadMaxima, null);
    }
}
