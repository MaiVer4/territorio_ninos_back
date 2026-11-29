package com.software.territoriodeninos.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AtraccionResponseDTO(
    Long id,
    String nombre,
    String descripcion,
    BigDecimal tarifaMinuto,
    String estado,
    LocalDateTime fechaCreacion,
    String tipo,
    Integer capacidadMaxima,
    Integer duracionMinutosBase,
    Integer toleranciaMinutos,
    Integer caidasLimite,
    Integer edadMinima,
    Integer edadMaxima,
    Integer ocupacionActiva,
    String imagenUrl,
    Boolean tieneOperarioAsignado,
    Long reportesAbiertos
) {
    public AtraccionResponseDTO(Long id, String nombre, String descripcion, BigDecimal tarifaMinuto, String estado, LocalDateTime fechaCreacion) {
        this(id, nombre, descripcion, tarifaMinuto, estado, fechaCreacion, "TEMPORIZADA", 1, 15, 0, 3, null, null, 0, null, false, 0L);
    }

    public AtraccionResponseDTO(Long id, String nombre, String descripcion, BigDecimal tarifaMinuto,
                                String estado, LocalDateTime fechaCreacion, String tipo,
                                Integer capacidadMaxima, Integer duracionMinutosBase,
                                Integer toleranciaMinutos, Integer caidasLimite) {
        this(id, nombre, descripcion, tarifaMinuto, estado, fechaCreacion, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, null, null, 0, null, false, 0L);
    }

    public AtraccionResponseDTO(Long id, String nombre, String descripcion, BigDecimal tarifaMinuto,
                                String estado, LocalDateTime fechaCreacion, String tipo,
                                Integer capacidadMaxima, Integer duracionMinutosBase,
                                Integer toleranciaMinutos, Integer caidasLimite,
                                Integer edadMinima, Integer edadMaxima) {
        this(id, nombre, descripcion, tarifaMinuto, estado, fechaCreacion, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, edadMinima, edadMaxima, 0, null, false, 0L);
    }

    public AtraccionResponseDTO(Long id, String nombre, String descripcion, BigDecimal tarifaMinuto,
                                String estado, LocalDateTime fechaCreacion, String tipo,
                                Integer capacidadMaxima, Integer duracionMinutosBase,
                                Integer toleranciaMinutos, Integer caidasLimite,
                                Integer edadMinima, Integer edadMaxima, Integer ocupacionActiva) {
        this(id, nombre, descripcion, tarifaMinuto, estado, fechaCreacion, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, edadMinima, edadMaxima, ocupacionActiva, null, false, 0L);
    }

    public AtraccionResponseDTO(Long id, String nombre, String descripcion, BigDecimal tarifaMinuto,
                                String estado, LocalDateTime fechaCreacion, String tipo,
                                Integer capacidadMaxima, Integer duracionMinutosBase,
                                Integer toleranciaMinutos, Integer caidasLimite,
                                Integer edadMinima, Integer edadMaxima, Integer ocupacionActiva,
                                String imagenUrl) {
        this(id, nombre, descripcion, tarifaMinuto, estado, fechaCreacion, tipo, capacidadMaxima, duracionMinutosBase, toleranciaMinutos, caidasLimite, edadMinima, edadMaxima, ocupacionActiva, imagenUrl, false, 0L);
    }
}
