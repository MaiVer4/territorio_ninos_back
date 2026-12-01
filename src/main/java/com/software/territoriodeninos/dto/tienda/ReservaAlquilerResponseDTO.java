package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.entity.ReservaAlquiler;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import com.software.territoriodeninos.util.MetodoPago;
import com.software.territoriodeninos.util.ModalidadPagoAlquiler;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ReservaAlquilerResponseDTO(
    Long id,
    String codigoReserva,
    String nombreCliente,
    String documentoCliente,
    String telefonoCliente,
    String correoCliente,
    LocalDate fechaEvento,
    String horaInicio,
    Integer horasAdicionales,
    String municipio,
    String direccionEvento,
    String observaciones,
    ModalidadPagoAlquiler modalidadPago,
    MetodoPago metodoPago,
    String codigoReferenciaPago,
    Integer porcentajeAnticipo,
    BigDecimal totalEstimado,
    BigDecimal montoPagado,
    BigDecimal saldoPendiente,
    boolean requiereCotizacionTransporte,
    boolean requiereCotizacionItems,
    EstadoReservaAlquiler estado,
    String notasAdmin,
    LocalDateTime fechaCreacion,
    List<ReservaAlquilerItemDTO> items
) {
    public static ReservaAlquilerResponseDTO fromEntity(ReservaAlquiler entity) {
        return fromEntity(entity, true);
    }

    public static ReservaAlquilerResponseDTO fromEntityPublico(ReservaAlquiler entity) {
        return fromEntity(entity, false);
    }

    private static ReservaAlquilerResponseDTO fromEntity(ReservaAlquiler entity, boolean incluirNotasAdmin) {
        List<ReservaAlquilerItemDTO> itemsDto = entity.getItems() != null
                ? entity.getItems().stream().map(ReservaAlquilerItemDTO::fromEntity).toList()
                : List.of();
        return new ReservaAlquilerResponseDTO(
                entity.getId(),
                entity.getCodigoReserva(),
                entity.getNombreCliente(),
                entity.getDocumentoCliente(),
                entity.getTelefonoCliente(),
                entity.getCorreoCliente(),
                entity.getFechaEvento(),
                entity.getHoraInicio(),
                entity.getHorasAdicionales(),
                entity.getMunicipio(),
                entity.getDireccionEvento(),
                entity.getObservaciones(),
                entity.getModalidadPago(),
                entity.getMetodoPago(),
                entity.getCodigoReferenciaPago(),
                entity.getPorcentajeAnticipo(),
                entity.getTotalEstimado(),
                entity.getMontoPagado(),
                entity.getSaldoPendiente(),
                Boolean.TRUE.equals(entity.getRequiereCotizacionTransporte()),
                Boolean.TRUE.equals(entity.getRequiereCotizacionItems()),
                entity.getEstado(),
                incluirNotasAdmin ? entity.getNotasAdmin() : null,
                entity.getFechaCreacion(),
                itemsDto
        );
    }
}
