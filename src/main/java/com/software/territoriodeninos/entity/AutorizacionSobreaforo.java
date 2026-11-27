package com.software.territoriodeninos.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "autorizaciones_sobreaforo", indexes = {
    @Index(name = "idx_sobreaforo_op_atr_estado", columnList = "operario_id, atraccion_id, usado, expira_en")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AutorizacionSobreaforo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operario_id", nullable = false, updatable = false)
    private Long operarioId;

    @Column(name = "atraccion_id", nullable = false, updatable = false)
    private Long atraccionId;

    @Column(name = "supervisor_id", updatable = false)
    private Long supervisorId;

    @Column(name = "supervisor_correo", length = 150, updatable = false)
    private String supervisorCorreo;

    @Column(name = "motivo", length = 500, updatable = false)
    private String motivo;

    @Column(name = "fecha_autorizacion", nullable = false, updatable = false)
    private LocalDateTime fechaAutorizacion;

    @Column(name = "expira_en", nullable = false, updatable = false)
    private LocalDateTime expiraEn;

    @Column(name = "usado", nullable = false)
    @Builder.Default
    private boolean usado = false;

    @PrePersist
    protected void onCreate() {
        if (this.fechaAutorizacion == null) {
            this.fechaAutorizacion = LocalDateTime.now();
        }
    }
}
