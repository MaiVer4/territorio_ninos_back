package com.software.territoriodeninos.service;

import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.LogEscaneoQr;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.repository.LogEscaneoQrRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Persiste registros de auditoría de escaneo QR en una transacción independiente (REQUIRES_NEW)
 * para que rechazos de negocio o rollback en la operación principal no reviertan ni envenenen
 * la transacción PostgreSQL principal.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogEscaneoQrService {

    private final LogEscaneoQrRepository logEscaneoQrRepository;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    public void registrarLogEscaneo(
            UUID uuid,
            boolean encontrado,
            Atraccion atraccion,
            Usuario operario,
            String ip,
            LocalDateTime timestampCliente,
            String resultado,
            String detalle,
            String codigoRaw
    ) {
        try {
            String ipSanitizada = ip;
            if (ipSanitizada != null && ipSanitizada.length() > 64) {
                ipSanitizada = ipSanitizada.substring(0, 64);
            }
            String codigoSanitizado = codigoRaw;
            if (codigoSanitizado != null && codigoSanitizado.length() > 120) {
                codigoSanitizado = codigoSanitizado.substring(0, 120);
            }
            LogEscaneoQr logEntity = LogEscaneoQr.builder()
                    .uuidLeido(uuid)
                    .codigoRaw(codigoSanitizado)
                    .ticketEncontrado(encontrado)
                    .atraccion(atraccion)
                    .operario(operario)
                    .direccionIp(ipSanitizada)
                    .timestampCliente(timestampCliente)
                    .fechaEscaneo(LocalDateTime.now())
                    .resultado(resultado)
                    .detalle(detalle)
                    .build();

            if (transactionManager != null) {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                txTemplate.executeWithoutResult(status -> logEscaneoQrRepository.save(logEntity));
            } else {
                logEscaneoQrRepository.save(logEntity);
            }
        } catch (Exception ex) {
            log.error("Error al persistir registro de auditoría en log_escaneo_qr: {}", ex.getMessage());
        }
    }
}
