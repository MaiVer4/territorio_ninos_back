package com.software.territoriodeninos.event;

import com.software.territoriodeninos.service.AtraccionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listener que ejecuta la invalidación de la caché del catálogo únicamente
 * tras confirmar exitosamente la transacción en base de datos.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogoInvalidadoListener {

    private final AtraccionService atraccionService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCatalogoInvalidado(CatalogoInvalidadoEvent event) {
        log.debug("Invalidando caché de catálogo tras commit (motivo: {})", event != null ? event.motivo() : "N/A");
        atraccionService.invalidarCacheCatalogo();
    }
}
