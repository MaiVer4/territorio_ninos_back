package com.software.territoriodeninos.dto.tienda;

import java.util.List;

public record TiendaConfigPublicaDTO(
    String nombreComercial,
    String eslogan,
    String direccion,
    String ciudad,
    String telefono,
    String horarioAtencion,
    String instagramHandle,
    String facebookHandle,
    String googleMapsUrl,
    boolean promoMiercolesActiva,
    String promoMiercolesTitulo,
    String promoMiercolesDetalle,
    Integer porcentajeAnticipoAlquiler,
    String politicasSeguridad
) {
}
