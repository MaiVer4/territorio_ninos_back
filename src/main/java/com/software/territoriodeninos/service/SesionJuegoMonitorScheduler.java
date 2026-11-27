package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.SesionJuegoResponseDTO;
import com.software.territoriodeninos.entity.SesionJuego;
import com.software.territoriodeninos.repository.SesionJuegoRepository;
import com.software.territoriodeninos.util.EstadoSesionJuego;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    /**
     * Monitoreo continuo de sesiones de juego activas cada 5 segundos (HU-30.01).
     * Identifica sesiones que cruzan el umbral de 2 minutos (<= 120s) restantes y emite alerta WebSocket.
     */
    @Scheduled(fixedDelayString = "${app.operacion.monitor-delay-ms:5000}")
    @Transactional
    public void monitorearSesionesPreExpiracion() {
        LocalDateTime now = LocalDateTime.now();
        List<SesionJuego> sesionesEnCurso = sesionJuegoRepository.findEnCursoConVencimientoHasta(now.plusSeconds(120));

        for (SesionJuego sesion : sesionesEnCurso) {
            if (sesion.getHoraFin() == null) {
                continue;
            }

            long segundosRestantes = Duration.between(now, sesion.getHoraFin()).toSeconds();
            Long atraccionId = sesion.getAtraccion().getId();

            // Umbral de 2 minutos (120 segundos) para pre-expiración (HU-30.01 / HU-30.02)
            if (segundosRestantes <= 120 && segundosRestantes > 0 && Boolean.FALSE.equals(sesion.getAlertaPreExpiracionEnviada())) {
                if (sesionJuegoRepository.marcarAlertaPreExpiracionSiEnCurso(sesion.getId()) > 0) {
                    sesion.setAlertaPreExpiracionEnviada(true);
                    SesionJuegoResponseDTO sesionDTO = operacionService.mapearSesionResponse(sesion);
                    ejecutarDespuesDeCommit(() -> webSocketPublisher.publicarAlertaPreExpiracion(atraccionId, sesionDTO));

                    log.info("Alerta pre-expiración emitida para sesión ID #{} ({}s restantes)",
                            sesion.getId(), segundosRestantes);
                }
            }

            // Expiración exacta en 00:00 (HU-31.01); el exceso se calcula dinámicamente sin escribir cada 5s
            if (segundosRestantes <= 0 && Boolean.FALSE.equals(sesion.getAlertaExpiracionEnviada())) {
                if (sesionJuegoRepository.marcarAlertaExpiracionSiEnCurso(sesion.getId()) > 0) {
                    sesion.setAlertaExpiracionEnviada(true);
                    SesionJuegoResponseDTO sesionDTO = operacionService.mapearSesionResponse(sesion);
                    ejecutarDespuesDeCommit(() -> webSocketPublisher.publicarTiempoExpirado(atraccionId, sesionDTO, null));

                    log.info("Tiempo expirado (00:00) emitido para sesión ID #{}", sesion.getId());
                }
            }
        }
    }

    private void ejecutarDespuesDeCommit(Runnable accion) {
        com.software.territoriodeninos.util.TransaccionUtil.ejecutarDespuesDeCommit(accion);
    }
}
