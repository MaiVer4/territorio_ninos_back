package com.software.territoriodeninos.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ejecuta acciones con efectos externos (WebSocket, caché, correo) solo tras confirmar la transacción.
 * Sin transacción activa, la acción se ejecuta de inmediato.
 */
public final class TransaccionUtil {

    private TransaccionUtil() {
    }

    public static void ejecutarDespuesDeCommit(Runnable accion) {
        if (accion == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }
}
