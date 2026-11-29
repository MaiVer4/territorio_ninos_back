package com.software.territoriodeninos.util;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.software.territoriodeninos.exception.ReglaNegocioException;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum MetodoPago {
    EFECTIVO,
    TARJETA,
    TARJETA_DEBITO,
    TARJETA_CREDITO,
    TRANSFERENCIA,
    DATAFONO,
    NEQUI,
    DAVIPLATA,
    PSE,
    MIXTO;

    public static final Set<MetodoPago> HABILITADOS_ONLINE = Collections.unmodifiableSet(EnumSet.of(
            NEQUI,
            PSE,
            TARJETA,
            TARJETA_DEBITO,
            TARJETA_CREDITO,
            DAVIPLATA,
            TRANSFERENCIA
    ));

    public static boolean esHabilitadoOnline(MetodoPago metodo) {
        return metodo != null && HABILITADOS_ONLINE.contains(metodo);
    }

    @JsonCreator
    public static MetodoPago fromString(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.trim().toUpperCase()
                .replace("Á", "A")
                .replace("É", "E")
                .replace("Í", "I")
                .replace("Ó", "O")
                .replace("Ú", "U");
        return switch (clean) {
            case "CASH", "EFECTIVO" -> EFECTIVO;
            case "CARD", "TARJETA" -> TARJETA;
            case "TARJETA_DEBITO", "DEBITO" -> TARJETA_DEBITO;
            case "TARJETA_CREDITO", "CREDITO" -> TARJETA_CREDITO;
            case "TRANSFER", "TRANSFERENCIA" -> TRANSFERENCIA;
            case "POS", "DATAFONO" -> DATAFONO;
            case "NEQUI" -> NEQUI;
            case "DAVIPLATA" -> DAVIPLATA;
            case "PSE" -> PSE;
            case "MIXTO" -> MIXTO;
            default -> {
                try {
                    yield MetodoPago.valueOf(clean);
                } catch (IllegalArgumentException e) {
                    throw new ReglaNegocioException("Método de pago no válido: '" + value +
                            "'. Métodos permitidos: EFECTIVO, TARJETA, TARJETA_DEBITO, TARJETA_CREDITO, TRANSFERENCIA, DATAFONO, NEQUI, DAVIPLATA, PSE, MIXTO");
                }
            }
        };
    }
}
