package com.software.territoriodeninos.entity;

import com.software.territoriodeninos.util.CanalVenta;
import com.software.territoriodeninos.util.EstadoVenta;
import com.software.territoriodeninos.util.MetodoPago;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "ventas", indexes = {
    @Index(name = "idx_venta_turno_caja", columnList = "turno_caja_id, fecha_venta DESC"),
    @Index(name = "idx_venta_cliente", columnList = "cliente_id"),
    @Index(name = "idx_venta_fecha", columnList = "fecha_venta DESC")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Venta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cliente_id", nullable = false, updatable = false)
    private Cliente cliente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "turno_caja_id", updatable = false)
    private TurnoCaja turnoCaja;

    @Enumerated(EnumType.STRING)
    @Column(name = "canal_venta", nullable = false, length = 20, updatable = false)
    @Builder.Default
    private CanalVenta canalVenta = CanalVenta.TAQUILLA;

    @Column(name = "codigo_orden", length = 40, updatable = false)
    private String codigoOrden;

    @Column(name = "idempotency_key", length = 100, unique = true, updatable = false)
    private String idempotencyKey;

    @Column(name = "idempotency_fingerprint", length = 64, updatable = false)
    private String idempotencyFingerprint;

    @Column(name = "monto_total", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal montoTotal;

    @Column(name = "subtotal", precision = 12, scale = 2, updatable = false)
    private BigDecimal subtotal;

    @Column(name = "descuento", precision = 12, scale = 2, updatable = false)
    @Builder.Default
    private BigDecimal descuento = BigDecimal.ZERO;

    @Column(name = "impuestos", precision = 12, scale = 2, updatable = false)
    @Builder.Default
    private BigDecimal impuestos = BigDecimal.ZERO;

    @Column(name = "monto_recibido", precision = 12, scale = 2)
    private BigDecimal montoRecibido;

    @Column(name = "cambio", precision = 12, scale = 2, updatable = false)
    @Builder.Default
    private BigDecimal cambio = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago", nullable = false, length = 30, updatable = false)
    private MetodoPago metodoPago;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_venta", nullable = false, length = 20)
    @Builder.Default
    private EstadoVenta estadoVenta = EstadoVenta.PAGADO;

    @Column(name = "fecha_venta", nullable = false, updatable = false)
    private LocalDateTime fechaVenta;

    @Column(name = "congelada", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private Boolean congelada = true;

    @Column(name = "observaciones", length = 500, updatable = false)
    private String observaciones;

    @OneToMany(mappedBy = "venta", cascade = {CascadeType.PERSIST, CascadeType.MERGE}, fetch = FetchType.LAZY)
    @Builder.Default
    private List<DetalleVenta> detalles = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (this.fechaVenta == null) {
            this.fechaVenta = LocalDateTime.now();
        }
        if (this.estadoVenta == null) {
            this.estadoVenta = EstadoVenta.PAGADO;
        }
        if (this.descuento == null) {
            this.descuento = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (this.impuestos == null) {
            this.impuestos = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (this.montoTotal == null) {
            this.montoTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (this.congelada == null) {
            this.congelada = true;
        }
        if (this.canalVenta == null) {
            this.canalVenta = CanalVenta.TAQUILLA;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        if (Boolean.TRUE.equals(this.congelada)) {
            throw new com.software.territoriodeninos.exception.ReglaNegocioException(
                    "Una venta ya procesada y congelada no puede ser modificada."
            );
        }
    }

    @PreRemove
    protected void onRemove() {
        throw new com.software.territoriodeninos.exception.ReglaNegocioException(
                "Las ventas son registros contables inmutables y no pueden ser eliminadas físicamente."
        );
    }

    public void addDetalle(DetalleVenta detalle) {
        if (Boolean.TRUE.equals(this.congelada) && this.id != null) {
            throw new com.software.territoriodeninos.exception.ReglaNegocioException(
                    "No se pueden añadir detalles a una venta ya congelada."
            );
        }
        if (this.detalles == null) {
            this.detalles = new ArrayList<>();
        }
        this.detalles.add(detalle);
        detalle.setVenta(this);
    }

    public void removeDetalle(DetalleVenta detalle) {
        if (Boolean.TRUE.equals(this.congelada) && this.id != null) {
            throw new com.software.territoriodeninos.exception.ReglaNegocioException(
                    "No se pueden remover detalles de una venta ya congelada."
            );
        }
        if (this.detalles != null) {
            this.detalles.remove(detalle);
            detalle.setVenta(null);
        }
    }
}
