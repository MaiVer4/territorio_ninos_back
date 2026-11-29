package com.software.territoriodeninos.event;

/**
 * Evento de dominio publicado cuando cambia el catálogo de atracciones o tarifas
 * y que debe invalidar el caché tras confirmar la transacción (AFTER_COMMIT).
 */
public record CatalogoInvalidadoEvent(String motivo) {
}
