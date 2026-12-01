package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.util.ModalidadPagoAlquiler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public record ReservaAlquilerRequestDTO(
    @NotBlank(message = "El nombre del responsable es obligatorio")
    @Size(max = 150)
    String nombreCliente,

    @NotBlank(message = "El número de documento es obligatorio")
    @Size(max = 30)
    String documentoCliente,

    @NotBlank(message = "El teléfono de contacto es obligatorio")
    @Size(max = 30)
    String telefonoCliente,

    @NotBlank(message = "El correo electrónico es obligatorio")
    @Email(message = "El correo electrónico no tiene un formato válido")
    @Size(max = 150)
    String correoCliente,

    @NotNull(message = "La fecha del evento es obligatoria")
    LocalDate fechaEvento,

    @NotBlank(message = "La hora de inicio es obligatoria")
    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "La hora de inicio debe tener formato HH:mm (00:00 - 23:59)")
    @Size(max = 20)
    String horaInicio,

    @Min(value = 0, message = "Las horas adicionales no pueden ser negativas")
    @Max(value = 8, message = "Máximo 8 horas adicionales")
    Integer horasAdicionales,

    @NotBlank(message = "El municipio es obligatorio")
    @Size(max = 80)
    String municipio,

    @NotBlank(message = "La dirección del evento es obligatoria")
    @Size(max = 255)
    String direccionEvento,

    @Size(max = 1000)
    String observaciones,

    @NotNull(message = "La modalidad de pago es obligatoria")
    ModalidadPagoAlquiler modalidadPago,

    String metodoPago,

    @Size(max = 100)
    String codigoReferenciaPago,

    @NotEmpty(message = "Debe seleccionar al menos un paquete de alquiler")
    @Size(max = 20, message = "No puede solicitar más de 20 paquetes en una misma reserva")
    @Valid
    List<ItemReservaAlquilerRequestDTO> items,

    String website
) {
}
