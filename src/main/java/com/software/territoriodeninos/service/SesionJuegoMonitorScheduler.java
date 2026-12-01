package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.SesionJuegoResponseDTO;
import com.software.territoriodeninos.entity.SesionJuego;
import com.software.territoriodeninos.repository.SesionJuegoRepository;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SesionJuegoMonitorScheduler {

    private final SesionJuegoRepository sesionJuegoRepository;
    private final OperacionWebSocketPublisher webSocketPublisher;
    private final OperacionService operacionService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    /**
     * Monitoreo continuo de sesiones de juego activas cada 5 segundos (HU-30.01).
     * Procesa cada sesión en una transacción independiente (sin mantener sesión Hibernate abierta ni duplicar UPDATEs).
     */
    @Scheduled(fixedDelayString = "${app.operacion.monitor-delay-ms:5000}")
    public void monitorearSesionesPreExpiracion() {
        LocalDateTime now = LocalDateTime.now();
        List<SesionJuego> sesionesEnCurso = sesionJuegoRepository.findEnCursoConVencimientoHasta(now.plusSeconds(120));

        for (SesionJuego sesion : sesionesEnCurso) {
            if (sesion == null || sesion.getHoraFin() == null || sesion.getAtraccion() == null) {
                continue;
            }
            try {
                procesarSesionIndividual(sesion, now);
            } catch (Exception ex) {
                log.error("Error procesando alerta de monitoreo para sesión ID #{}: {}", sesion.getId(), ex.getMessage());
            }
        }
    }

    private void procesarSesionIndividual(SesionJuego sesion, LocalDateTime now) {
        long segundosRestantes = Duration.between(now, sesion.getHoraFin()).toSeconds();
        Long atraccionId = sesion.getAtraccion().getId();

        // Umbral de 2 minutos (120 segundos) para pre-expiración (HU-30.01 / HU-30.02)
        if (segundosRestantes <= 120 && segundosRestantes > 0 && Boolean.FALSE.equals(sesion.getAlertaPreExpiracionEnviada())) {
            int actualizadas = ejecutarEnTx(() -> sesionJuegoRepository.marcarAlertaPreExpiracionSiEnCurso(sesion.getId()));
            if (actualizadas > 0) {
                sesion.setAlertaPreExpiracionEnviada(true);
                SesionJuegoResponseDTO sesionDTO = operacionService.mapearSesionResponse(sesion);
                webSocketPublisher.publicarAlertaPreExpiracion(atraccionId, sesionDTO);
                log.info("Alerta pre-expiración emitida para sesión ID #{} ({}s restantes)",
                        sesion.getId(), segundosRestantes);
            }
        }

        // Expiración exacta en 00:00 (HU-31.01)
        if (segundosRestantes <= 0 && Boolean.FALSE.equals(sesion.getAlertaExpiracionEnviada())) {
            int actualizadas = ejecutarEnTx(() -> sesionJuegoRepository.marcarAlertaExpiracionSiEnCurso(sesion.getId()));
            if (actualizadas > 0) {
                sesion.setAlertaExpiracionEnviada(true);
                SesionJuegoResponseDTO sesionDTO = operacionService.mapearSesionResponse(sesion);
                webSocketPublisher.publicarTiempoExpirado(atraccionId, sesionDTO, null);
                log.info("Tiempo expirado (00:00) emitido para sesión ID #{}", sesion.getId());
            }
        }
    }

    private int ejecutarEnTx(java.util.function.IntSupplier accion) {
        if (transactionManager == null) {
            return accion.getAsInt();
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Integer res = tx.execute(status -> accion.getAsInt());
        return res != null ? res : 0;
    }
}
