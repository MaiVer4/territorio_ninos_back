package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;

public enum TipoReporteExportacion {
    TURNOS,
    ROTACION,
    INCIDENTES;

    public static TipoReporteExportacion fromString(String value) {
        if (value == null || value.isBlank()) {
            return TURNOS;
        }
        try {
            return TipoReporteExportacion.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new ReglaNegocioException(
                    "Tipo de reporte inválido: '" + value + "'. Valores permitidos: TURNOS, ROTACION, INCIDENTES."
            );
        }
    }
}
