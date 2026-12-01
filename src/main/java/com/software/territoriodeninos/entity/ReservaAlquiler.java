package com.software.territoriodeninos.entity;

import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import com.software.territoriodeninos.util.MetodoPago;
import com.software.territoriodeninos.util.ModalidadPagoAlquiler;
import jakarta.persistence.*;
import lombok.*;

import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reservas_alquiler")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReservaAlquiler {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @Builder.Default
    private Long version = 0L;

    @Column(name = "codigo_reserva", nullable = false, unique = true, length = 40)
    private String codigoReserva;

    @Column(name = "idempotency_key", length = 100, unique = true)
    private String idempotencyKey;

    @Column(name = "idempotency_fingerprint", length = 64)
    private String idempotencyFingerprint;

    @Column(name = "nombre_cliente", nullable = false, length = 150)
    private String nombreCliente;

    @Column(name = "documento_cliente", nullable = false, length = 30)
    private String documentoCliente;

    @Column(name = "telefono_cliente", nullable = false, length = 30)
    private String telefonoCliente;

    @Column(name = "correo_cliente", nullable = false, length = 150)
    private String correoCliente;

    @Column(name = "fecha_evento", nullable = false)
    private LocalDate fechaEvento;

    @Column(name = "hora_inicio", nullable = false, length = 20)
    private String horaInicio;

    @Column(name = "horas_adicionales", nullable = false)
    @Builder.Default
    private Integer horasAdicionales = 0;

    @Column(nullable = false, length = 80)
    private String municipio;

    @Column(name = "direccion_evento", nullable = false, length = 255)
    private String direccionEvento;

    @Column(length = 1000)
    private String observaciones;

    @Enumerated(EnumType.STRING)
    @Column(name = "modalidad_pago", nullable = false, length = 20)
    private ModalidadPagoAlquiler modalidadPago;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago", length = 30)
    private MetodoPago metodoPago;

    @Column(name = "codigo_referencia_pago", length = 100)
    private String codigoReferenciaPago;

    @Column(name = "porcentaje_anticipo", nullable = false)
    @Builder.Default
    private Integer porcentajeAnticipo = 50;

    @Column(name = "total_estimado", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalEstimado = BigDecimal.ZERO;

    @Column(name = "monto_pagado", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal montoPagado = BigDecimal.ZERO;

    @Column(name = "saldo_pendiente", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal saldoPendiente = BigDecimal.ZERO;

    @Column(name = "requiere_cotizacion_transporte", nullable = false)
    @Builder.Default
    private Boolean requiereCotizacionTransporte = false;

    @Column(name = "requiere_cotizacion_items", nullable = false)
    @Builder.Default
    private Boolean requiereCotizacionItems = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    @Builder.Default
    private EstadoReservaAlquiler estado = EstadoReservaAlquiler.PENDIENTE;

    @Column(name = "notas_admin", length = 1000)
    private String notasAdmin;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @BatchSize(size = 50)
    @OneToMany(mappedBy = "reserva", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @Builder.Default
    private List<ReservaAlquilerItem> items = new ArrayList<>();

    public void addItem(ReservaAlquilerItem item) {
        items.add(item);
        item.setReserva(this);
    }

    @PrePersist
    protected void onCreate() {
        if (this.fechaCreacion == null) {
            this.fechaCreacion = LocalDateTime.now();
        }
        if (this.estado == null) this.estado = EstadoReservaAlquiler.PENDIENTE;
        if (this.horasAdicionales == null) this.horasAdicionales = 0;
        if (this.porcentajeAnticipo == null) this.porcentajeAnticipo = 50;
        if (this.totalEstimado == null) this.totalEstimado = BigDecimal.ZERO;
        if (this.montoPagado == null) this.montoPagado = BigDecimal.ZERO;
        if (this.saldoPendiente == null) this.saldoPendiente = BigDecimal.ZERO;
        if (this.requiereCotizacionTransporte == null) this.requiereCotizacionTransporte = false;
        if (this.requiereCotizacionItems == null) this.requiereCotizacionItems = false;
    }

    @PreUpdate
    protected void onUpdate() {
        this.fechaActualizacion = LocalDateTime.now();
    }
}
