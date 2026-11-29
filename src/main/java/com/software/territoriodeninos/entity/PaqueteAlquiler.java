package com.software.territoriodeninos.entity;

import com.software.territoriodeninos.util.CategoriaAlquiler;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "paquetes_alquiler")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaqueteAlquiler {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 60)
    private String codigo;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 60)
    private CategoriaAlquiler categoria;

    @Column(length = 500)
    private String descripcion;

    @Column(name = "imagen_url", length = 500)
    private String imagenUrl;

    @Column(precision = 12, scale = 2)
    private BigDecimal precio;

    @Column(name = "bajo_cotizacion", nullable = false)
    @Builder.Default
    private Boolean bajoCotizacion = false;

    @Column(name = "horas_incluidas", nullable = false)
    @Builder.Default
    private Integer horasIncluidas = 4;

    @Column(name = "operarios_incluidos", nullable = false)
    @Builder.Default
    private Integer operariosIncluidos = 1;

    @Column(name = "incluye_transporte_armenia", nullable = false)
    @Builder.Default
    private Boolean incluyeTransporteArmenia = true;

    @Column(nullable = false)
    @Builder.Default
    private Boolean destacado = false;

    @Column(name = "etiqueta_especial", length = 80)
    private String etiquetaEspecial;

    @Column(name = "orden_visual", nullable = false)
    @Builder.Default
    private Integer ordenVisual = 0;

    @Column(nullable = false)
    @Builder.Default
    private Boolean activo = true;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @PrePersist
    protected void onCreate() {
        if (this.fechaCreacion == null) {
            this.fechaCreacion = LocalDateTime.now();
        }
        if (this.bajoCotizacion == null) this.bajoCotizacion = false;
        if (this.horasIncluidas == null) this.horasIncluidas = 4;
        if (this.operariosIncluidos == null) this.operariosIncluidos = 1;
        if (this.incluyeTransporteArmenia == null) this.incluyeTransporteArmenia = true;
        if (this.destacado == null) this.destacado = false;
        if (this.ordenVisual == null) this.ordenVisual = 0;
        if (this.activo == null) this.activo = true;
    }
}
