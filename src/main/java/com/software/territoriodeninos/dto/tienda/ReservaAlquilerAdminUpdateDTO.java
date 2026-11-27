package com.software.territoriodeninos.dto.tienda;

import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ReservaAlquilerAdminUpdateDTO(
    EstadoReservaAlquiler estado,

    @DecimalMin(value = "0.00", message = "El total estimado no puede ser negativo")
    BigDecimal totalEstimado,

    @DecimalMin(value = "0.00", message = "El monto pagado no puede ser negativo")
    BigDecimal montoPagado,

    @Size(max = 1000, message = "Las notas administrativas no pueden superar 1000 caracteres")
    String notasAdmin
) {
}
