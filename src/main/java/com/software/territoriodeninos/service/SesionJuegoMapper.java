package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ColaAtraccionResponseDTO;
import com.software.territoriodeninos.dto.SesionJuegoResponseDTO;
import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.Cliente;
import com.software.territoriodeninos.entity.DetalleVenta;
import com.software.territoriodeninos.entity.Menor;
import com.software.territoriodeninos.entity.SesionJuego;
import com.software.territoriodeninos.entity.Ticket;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.entity.Venta;
import com.software.territoriodeninos.util.EstadoSesionJuego;
import com.software.territoriodeninos.util.NombreRol;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Componente dedicado al mapeo y redacción de PII en DTOs de sesiones de juego y colas.
 */
@Component
public class SesionJuegoMapper {

    public SesionJuegoResponseDTO mapearSesionResponse(SesionJuego sesion) {
        Atraccion at = sesion.getAtraccion();
        Menor menor = sesion.getMenor();
        Ticket ticket = sesion.getTicket();
        DetalleVenta detalle = ticket != null ? ticket.getDetalleVenta() : null;
        Venta venta = detalle != null ? detalle.getVenta() : null;
        Cliente cliente = venta != null ? venta.getCliente() : (menor != null ? menor.getCliente() : null);
        Usuario op = sesion.getOperario();

        int segundosRestantes;
        LocalDateTime now = LocalDateTime.now();
        int excesoGuardado = sesion.getSegundosExceso() != null ? sesion.getSegundosExceso() : 0;
        int segundosExcesoActual = excesoGuardado;

        if (EstadoSesionJuego.PAUSADA.equals(sesion.getEstadoSesion())) {
            segundosRestantes = sesion.getTiempoRestantePausa() != null ? sesion.getTiempoRestantePausa() : 0;
        } else if (EstadoSesionJuego.EN_CURSO.equals(sesion.getEstadoSesion())) {
            if (sesion.getHoraFin() != null) {
                long diff = Duration.between(now, sesion.getHoraFin()).toSeconds();
                segundosRestantes = (int) Math.max(0, diff);
                if (now.isAfter(sesion.getHoraFin())) {
                    int toleranciaMin = at != null && at.getToleranciaMinutos() != null ? at.getToleranciaMinutos() : 0;
                    long segundosDespuesFin = Duration.between(sesion.getHoraFin(), now).toSeconds();
                    long segundosTolerancia = toleranciaMin * 60L;
                    int excesoCalculado = segundosDespuesFin > segundosTolerancia
                            ? (int) (segundosDespuesFin - segundosTolerancia)
                            : 0;
                    segundosExcesoActual = Math.max(excesoGuardado, excesoCalculado);
                }
            } else {
                segundosRestantes = 0;
            }
        } else {
            segundosRestantes = 0;
        }

        boolean preExp = Boolean.TRUE.equals(sesion.getAlertaPreExpiracionEnviada()) ||
                (EstadoSesionJuego.EN_CURSO.equals(sesion.getEstadoSesion()) && segundosRestantes <= 120 && segundosRestantes > 0);
        boolean tiempoExp = EstadoSesionJuego.EN_CURSO.equals(sesion.getEstadoSesion()) && segundosRestantes <= 0;

        return new SesionJuegoResponseDTO(
                sesion.getId(),
                ticket != null ? ticket.getUuidCodigo() : null,
                at != null ? at.getId() : null,
                at != null ? at.getNombre() : "Atracción",
                menor != null ? menor.getId() : null,
                menor != null ? menor.getNombreCompleto() : "Menor",
                menor != null ? (menor.getEdadActual() != null ? menor.getEdadActual() : menor.getEdad()) : null,
                cliente != null ? cliente.getNombreCompleto() : "Acudiente",
                cliente != null ? cliente.getTelefono() : "N/A",
                cliente != null ? cliente.getNumeroDocumento() : "N/A",
                op != null ? op.getNombre() : "Operario",
                op != null ? op.getCorreo() : "N/A",
                sesion.getHoraInicio(),
                sesion.getHoraFin(),
                sesion.getDuracionSegundos(),
                segundosRestantes,
                sesion.getTiempoRestantePausa(),
                sesion.getFechaPausa(),
                sesion.getEstadoSesion() != null ? sesion.getEstadoSesion().name() : "EN_CURSO",
                segundosExcesoActual,
                sesion.getIntentosTotales(),
                sesion.getIntentosRestantes(),
                preExp,
                tiempoExp
        );
    }

    public ColaAtraccionResponseDTO redactarPiiSiTaquillero(ColaAtraccionResponseDTO cola, Usuario usuario) {
        if (cola == null || usuario == null || usuario.getRol() == null
                || !NombreRol.TAQUILLERO.equals(usuario.getRol().getNombre())
                || cola.sesionesActivas() == null) {
            return cola;
        }
        List<SesionJuegoResponseDTO> sesionesSinPii = cola.sesionesActivas().stream()
                .map(s -> new SesionJuegoResponseDTO(
                        s.sesionId(),
                        s.ticketUuid(),
                        s.atraccionId(),
                        s.atraccionNombre(),
                        s.menorId(),
                        s.menorNombre(),
                        s.menorEdad(),
                        "Acudiente",
                        null,
                        null,
                        s.operarioNombre(),
                        null,
                        s.horaInicio(),
                        s.horaFin(),
                        s.duracionSegundos(),
                        s.segundosRestantes(),
                        s.tiempoRestantePausa(),
                        s.fechaPausa(),
                        s.estadoSesion(),
                        s.segundosExceso(),
                        s.intentosTotales(),
                        s.intentosRestantes(),
                        s.alertaPreExpiracion(),
                        s.tiempoExpirado()
                ))
                .toList();
        return new ColaAtraccionResponseDTO(
                cola.atraccionId(),
                cola.atraccionNombre(),
                cola.capacidadMaxima(),
                cola.ocupacionActiva(),
                cola.cuposDisponibles(),
                sesionesSinPii,
                cola.timestampServidor()
        );
    }
}
