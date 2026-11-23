package com.software.territoriodeninos.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("FechaUtils - Pruebas de parseo flexible de fechas")
class FechaUtilsTest {

    @Test
    @DisplayName("Debe parsear formatos ISO, con espacio y solo fecha ajustando inicio o fin del día")
    void testParsearFechaFlexible_FormatosValidos() {
        LocalDateTime dtIso = FechaUtils.parsearFechaFlexible("2026-11-23T10:30:00", false);
        assertEquals(LocalDateTime.of(2026, 11, 23, 10, 30, 0), dtIso);

        LocalDateTime dtEspacio = FechaUtils.parsearFechaFlexible("2026-11-23 14:15:05", false);
        assertEquals(LocalDateTime.of(2026, 11, 23, 14, 15, 5), dtEspacio);

        LocalDateTime inicioDia = FechaUtils.parsearFechaFlexible("2026-11-23", false);
        assertEquals(2026, inicioDia.getYear());
        assertEquals(0, inicioDia.getHour());

        LocalDateTime finDia = FechaUtils.parsearFechaFlexible("2026-11-23", true);
        assertEquals(23, finDia.getHour());
        assertEquals(59, finDia.getMinute());
    }

    @Test
    @DisplayName("Debe retornar null ante cadenas nulas, vacías o inválidas")
    void testParsearFechaFlexible_Invalidos() {
        assertNull(FechaUtils.parsearFechaFlexible(null, false));
        assertNull(FechaUtils.parsearFechaFlexible("   ", false));
        assertNull(FechaUtils.parsearFechaFlexible("no-es-fecha", false));
    }
}
