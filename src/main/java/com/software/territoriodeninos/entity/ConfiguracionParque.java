package com.software.territoriodeninos.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "configuracion_parque")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConfiguracionParque {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @Builder.Default
    private Long version = 0L;

    @Column(nullable = false)
    private String nombreParque;

    private String nombreComercial;

    private String razonSocial;

    @Column(nullable = false)
    private String nit;

    private String direccion;

    private String telefono;

    private String ciudad;

    @Column(length = 2000)
    private String politicasSeguridad;

    @Builder.Default
    private Integer anchoPapelMm = 80;

    private String mensajePie;

    @Column(length = 2000)
    private String pieTicketLegal;

    @Column(nullable = false)
    @Builder.Default
    private Integer tiempoGraciaGeneralSegundos = 60;

    @Column(name = "aplica_impuesto", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private Boolean aplicaImpuesto = true;

    @Column(name = "porcentaje_impuesto", precision = 5, scale = 2, nullable = false, columnDefinition = "numeric(5,2) default 0.00")
    @Builder.Default
    private BigDecimal porcentajeImpuesto = BigDecimal.ZERO;

    @Builder.Default
    private String eslogan = "Inflamos tu Diversión";

    @Builder.Default
    private String horarioAtencion = "Lunes a Domingo · 2:00 PM a 9:00 PM";

    @Builder.Default
    private String instagramHandle = "@_territorio.de.ninos_";

    @Builder.Default
    private String facebookHandle = "territorio.de.ninos_";

    @Column(length = 500)
    @Builder.Default
    private String googleMapsUrl = "https://maps.google.com/?q=Estadio+Centenario+Armenia+Quindio";

    @Column(nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private Boolean promoMiercolesActiva = true;

    @Builder.Default
    private String promoMiercolesTitulo = "¡Miércoles 2x1 en todas nuestras atracciones!";

    @Column(length = 600)
    @Builder.Default
    private String promoMiercolesDetalle = "Los miércoles te diviertes el doble en atracciones disponibles y disfrutas súper descuentos en todo nuestro Mall de Comidas. Aplica únicamente para consumo en punto físico. Sujeto a condiciones climáticas.";

    @Column(nullable = false, columnDefinition = "integer default 50")
    @Builder.Default
    private Integer porcentajeAnticipoAlquiler = 50;

    @PrePersist
    @PreUpdate
    protected void asegurarValoresPorDefecto() {
        if (this.aplicaImpuesto == null) {
            this.aplicaImpuesto = true;
        }
        if (this.porcentajeImpuesto == null) {
            this.porcentajeImpuesto = BigDecimal.ZERO.setScale(2, java.math.RoundingMode.HALF_UP);
        }
        if (this.tiempoGraciaGeneralSegundos == null) {
            this.tiempoGraciaGeneralSegundos = 60;
        }
        if (this.anchoPapelMm == null) {
            this.anchoPapelMm = 80;
        }
        if (this.eslogan == null || this.eslogan.isBlank()) {
            this.eslogan = "Inflamos tu Diversión";
        }
        if (this.horarioAtencion == null || this.horarioAtencion.isBlank()) {
            this.horarioAtencion = "Lunes a Domingo · 2:00 PM a 9:00 PM";
        }
        if (this.instagramHandle == null || this.instagramHandle.isBlank()) {
            this.instagramHandle = "@_territorio.de.ninos_";
        }
        if (this.facebookHandle == null || this.facebookHandle.isBlank()) {
            this.facebookHandle = "territorio.de.ninos_";
        }
        if (this.googleMapsUrl == null || this.googleMapsUrl.isBlank()) {
            this.googleMapsUrl = "https://maps.google.com/?q=Estadio+Centenario+Armenia+Quindio";
        }
        if (this.promoMiercolesActiva == null) {
            this.promoMiercolesActiva = true;
        }
        if (this.promoMiercolesTitulo == null || this.promoMiercolesTitulo.isBlank()) {
            this.promoMiercolesTitulo = "¡Miércoles 2x1 en todas nuestras atracciones!";
        }
        if (this.promoMiercolesDetalle == null || this.promoMiercolesDetalle.isBlank()) {
            this.promoMiercolesDetalle = "Los miércoles te diviertes el doble en atracciones disponibles y disfrutas súper descuentos en todo nuestro Mall de Comidas. Aplica únicamente para consumo en punto físico. Sujeto a condiciones climáticas.";
        }
        if (this.porcentajeAnticipoAlquiler == null) {
            this.porcentajeAnticipoAlquiler = 50;
        }
    }
}
