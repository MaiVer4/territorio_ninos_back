package com.software.territoriodeninos.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TransaccionUtilTest {

    @AfterEach
    void limpiarSincronizacion() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void ejecutarDespuesDeCommit_sinTransaccion_ejecutaInmediatamente() {
        AtomicInteger contador = new AtomicInteger(0);
        TransaccionUtil.ejecutarDespuesDeCommit(contador::incrementAndGet);
        assertEquals(1, contador.get());
    }

    @Test
    void ejecutarDespuesDeCommit_conTransaccionActiva_ejecutaSoloAlCommit() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        AtomicInteger contador = new AtomicInteger(0);

        TransaccionUtil.ejecutarDespuesDeCommit(contador::incrementAndGet);
        assertEquals(0, contador.get());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        assertEquals(1, contador.get());
    }
}
