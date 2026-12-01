package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.TicketConsultaDTO;
import com.software.territoriodeninos.entity.*;
import com.software.territoriodeninos.exception.RecursoNoEncontradoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.AsignacionOperarioRepository;
import com.software.territoriodeninos.repository.TarifaTiempoRepository;
import com.software.territoriodeninos.repository.TicketRepository;
import com.software.territoriodeninos.security.AuthenticatedUserProvider;
import com.software.territoriodeninos.util.EstadoAsignacion;
import com.software.territoriodeninos.util.NombreRol;
import com.software.territoriodeninos.util.TipoTarifa;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TicketServiceImpl implements TicketService {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final TicketRepository ticketRepository;
    private final TarifaTiempoRepository tarifaTiempoRepository;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TarifaResolucionService tarifaResolucionService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private AuthenticatedUserProvider authenticatedUserProvider;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private AsignacionOperarioRepository asignacionOperarioRepository;

    private TarifaResolucionService resolverTarifa() {
        return tarifaResolucionService != null ? tarifaResolucionService : new TarifaResolucionService();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TicketConsultaDTO> buscarTickets(String criterio) {
        if (criterio == null || criterio.isBlank()) {
            throw new ReglaNegocioException("El criterio de búsqueda es obligatorio (cédula de acudiente o UUID)");
        }

        String criterioLimpio = criterio.trim();
        List<Ticket> tickets = new ArrayList<>();

        if (UUID_PATTERN.matcher(criterioLimpio).matches()) {
            try {
                UUID uuid = UUID.fromString(criterioLimpio);
                Optional<Ticket> optTicket = ticketRepository.findByUuidCodigo(uuid);
                optTicket.ifPresent(tickets::add);
            } catch (IllegalArgumentException e) {
                log.warn("Criterio '{}' aparentaba ser UUID pero no pudo ser parseado", criterioLimpio);
            }
        }

        // Si no se encontró por UUID o el criterio no era UUID, buscamos por cédula de acudiente (acotado a 200 recientes)
        if (tickets.isEmpty()) {
            tickets = ticketRepository.buscarPorDocumentoAcudiente(criterioLimpio, PageRequest.of(0, 200));
        }

        if (tickets.isEmpty()) {
            return Collections.emptyList();
        }

        Long atraccionRestringidaId = resolverAtraccionRestringidaSiOperario();
        if (atraccionRestringidaId != null) {
            tickets = tickets.stream()
                    .filter(t -> t.getDetalleVenta() != null
                            && t.getDetalleVenta().getAtraccion() != null
                            && atraccionRestringidaId.equals(t.getDetalleVenta().getAtraccion().getId()))
                    .toList();
            if (tickets.isEmpty()) {
                return Collections.emptyList();
            }
        }

        return mapearTicketsAConsultaDTO(tickets);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketConsultaDTO obtenerTicketPorUuid(UUID uuid) {
        if (uuid == null) {
            throw new ReglaNegocioException("El UUID del ticket es obligatorio");
        }

        Long atraccionRestringidaId = resolverAtraccionRestringidaSiOperario();
        Ticket ticket = ticketRepository.findByUuidCodigo(uuid)
                .orElseThrow(() -> new RecursoNoEncontradoException("Ticket no encontrado con UUID: " + uuid));

        if (atraccionRestringidaId != null) {
            Long atrTicket = (ticket.getDetalleVenta() != null && ticket.getDetalleVenta().getAtraccion() != null)
                    ? ticket.getDetalleVenta().getAtraccion().getId()
                    : null;
            if (!atraccionRestringidaId.equals(atrTicket)) {
                throw new AccessDeniedException("No tiene permisos para consultar boletas de otra atracción.");
            }
        }

        return mapearTicketsAConsultaDTO(List.of(ticket)).get(0);
    }

    private Long resolverAtraccionRestringidaSiOperario() {
        if (authenticatedUserProvider == null) {
            return null;
        }
        Usuario usuario = authenticatedUserProvider.requerirUsuarioActivo(null);
        if (authenticatedUserProvider.tieneRol(usuario, NombreRol.OPERARIO)) {
            if (asignacionOperarioRepository == null) {
                throw new AccessDeniedException("No es posible verificar la estación asignada al operario.");
            }
            AsignacionOperario asignacion = asignacionOperarioRepository
                    .findByUsuarioIdAndEstado(usuario.getId(), EstadoAsignacion.ACTIVA)
                    .orElseThrow(() -> new AccessDeniedException(
                            "El operario no tiene una estación activa asignada para consultar boletas."));
            if (asignacion.getAtraccion() == null || asignacion.getAtraccion().getId() == null) {
                throw new AccessDeniedException("Estación asignada inválida para consultar boletas.");
            }
            return asignacion.getAtraccion().getId();
        }
        return null;
    }

    private List<TicketConsultaDTO> mapearTicketsAConsultaDTO(List<Ticket> tickets) {
        Set<Long> tarifaTiempoIds = tickets.stream()
                .map(Ticket::getDetalleVenta)
                .filter(Objects::nonNull)
                .map(DetalleVenta::getTarifaTiempoId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, Integer> minutosPorTarifaId = Collections.emptyMap();
        if (!tarifaTiempoIds.isEmpty()) {
            minutosPorTarifaId = tarifaTiempoRepository.findAllById(tarifaTiempoIds).stream()
                    .collect(Collectors.toMap(
                            TarifaTiempo::getId,
                            TarifaTiempo::getDuracionMinutos,
                            (existente, reemplazo) -> existente
                    ));
        }

        final Map<Long, Integer> mapaMinutos = minutosPorTarifaId;

        return tickets.stream()
                .map(t -> construirTicketConsultaDTO(t, mapaMinutos))
                .toList();
    }

    private TicketConsultaDTO construirTicketConsultaDTO(Ticket t, Map<Long, Integer> mapaMinutos) {
        DetalleVenta dv = t.getDetalleVenta();
        Atraccion atraccion = dv != null ? dv.getAtraccion() : null;
        Venta venta = dv != null ? dv.getVenta() : null;
        Cliente cliente = venta != null ? venta.getCliente() : null;
        Menor menor = t.getMenor() != null ? t.getMenor() : (dv != null ? dv.getMenor() : null);

        Integer minutosContratados = null;
        if (dv != null && dv.getTipoTarifa() != null) {
            if (TipoTarifa.TIEMPO.equals(dv.getTipoTarifa()) && dv.getTarifaTiempoId() != null) {
                minutosContratados = mapaMinutos.get(dv.getTarifaTiempoId());
            } else if (TipoTarifa.MINUTO_BASE.equals(dv.getTipoTarifa())) {
                minutosContratados = resolverTarifa().resolverDuracionBase(atraccion);
            }
        }

        return new TicketConsultaDTO(
                t.getUuidCodigo(),
                t.getEstadoTicket(),
                minutosContratados,
                t.getFechaEmision(),
                menor != null ? menor.getId() : null,
                menor != null ? menor.getNombreCompleto() : null,
                menor != null ? menor.getNumeroDocumento() : null,
                atraccion != null ? atraccion.getId() : null,
                atraccion != null ? atraccion.getNombre() : null,
                dv != null ? dv.getTipoTarifa() : null,
                venta != null ? venta.getId() : null,
                dv != null ? dv.getId() : null,
                cliente != null ? cliente.getId() : null,
                cliente != null ? cliente.getNumeroDocumento() : null,
                cliente != null ? cliente.getNombreCompleto() : null,
                t.getHoraIngresoEstimada(),
                com.software.territoriodeninos.util.IngresoTextoFormatter.texto(
                        t.getHoraIngresoEstimada(), atraccion != null ? atraccion.getTipo() : null)
        );
    }
}
