package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.TarifaEventoResponseDTO;
import com.software.territoriodeninos.dto.TarifaTiempoResponseDTO;
import com.software.territoriodeninos.dto.tienda.CatalogoAtraccionOnlineDTO;
import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.ConfiguracionParque;
import com.software.territoriodeninos.entity.TarifaEvento;
import com.software.territoriodeninos.entity.TarifaTiempo;
import com.software.territoriodeninos.repository.*;
import com.software.territoriodeninos.util.EstadoAtraccion;
import com.software.territoriodeninos.util.EstadoSesionJuego;
import com.software.territoriodeninos.util.IngresoTextoFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Servicio cohesivo responsable de construir el catálogo público de atracciones,
 * tarifas activas, ocupación en tiempo real e impuestos aplicables para la tienda web.
 */
@Service
@RequiredArgsConstructor
public class TiendaCatalogoService {

    private static final List<EstadoSesionJuego> ESTADOS_SESION_ACTIVAS =
            List.of(EstadoSesionJuego.EN_CURSO, EstadoSesionJuego.PAUSADA);

    private final AtraccionRepository atraccionRepository;
    private final TarifaTiempoRepository tarifaTiempoRepository;
    private final TarifaEventoRepository tarifaEventoRepository;
    private final ConfiguracionParqueRepository configuracionParqueRepository;
    private final SesionJuegoRepository sesionJuegoRepository;
    private final EstimadorIngresoService estimadorIngresoService;

    @Transactional(readOnly = true)
    public List<CatalogoAtraccionOnlineDTO> obtenerCatalogoPublico() {
        List<Atraccion> atracciones = atraccionRepository.findByEstadoInOrderByNombreAsc(
                List.of(EstadoAtraccion.ACTIVO)
        );
        if (atracciones == null || atracciones.isEmpty()) {
            return List.of();
        }

        List<Long> atraccionIds = atracciones.stream()
                .map(Atraccion::getId)
                .filter(Objects::nonNull)
                .toList();

        Map<Long, Integer> ocupacionPorAtraccion = obtenerOcupacionActiva(atraccionIds);
        Map<Long, Atraccion> atraccionesPorId = indexarAtraccionesPorId(atracciones);
        Map<Long, Integer> duracionesTarifaTiempo = new HashMap<>();
        Map<Long, List<TarifaTiempoResponseDTO>> tarifasTiempoPorAtraccion = new HashMap<>();
        Map<Long, List<TarifaEventoResponseDTO>> tarifasEventoPorAtraccion = new HashMap<>();

        if (!atraccionIds.isEmpty()) {
            cargarTarifasTiempo(atraccionIds, atraccionesPorId, duracionesTarifaTiempo, tarifasTiempoPorAtraccion);
            cargarTarifasEvento(atraccionIds, atraccionesPorId, tarifasEventoPorAtraccion);
        }

        BigDecimal porcentajeImpuesto = obtenerPorcentajeImpuesto();
        Map<Long, LocalDateTime> proximosIngresos = estimadorIngresoService != null
                ? estimadorIngresoService.estimarProximoIngresoBatch(atracciones, LocalDateTime.now(), duracionesTarifaTiempo)
                : Collections.emptyMap();

        List<CatalogoAtraccionOnlineDTO> resultado = new ArrayList<>();
        for (Atraccion atr : atracciones) {
            List<TarifaTiempoResponseDTO> ttDTOs = tarifasTiempoPorAtraccion.getOrDefault(atr.getId(), List.of());
            List<TarifaEventoResponseDTO> teDTOs = tarifasEventoPorAtraccion.getOrDefault(atr.getId(), List.of());

            boolean disponible = atr.getEstado() == EstadoAtraccion.ACTIVO
                    && (!ttDTOs.isEmpty() || !teDTOs.isEmpty() || atr.getTarifaMinuto() != null);
            int capacidad = atr.getCapacidadMaxima() != null ? atr.getCapacidadMaxima() : 1;
            int ocupacionActual = ocupacionPorAtraccion.getOrDefault(atr.getId(), 0);
            int cuposLibres = Math.max(0, capacidad - ocupacionActual);
            LocalDateTime horaProximoIngreso = proximosIngresos != null ? proximosIngresos.get(atr.getId()) : null;
            String ingresoTexto = IngresoTextoFormatter.texto(horaProximoIngreso, atr.getTipo());

            resultado.add(new CatalogoAtraccionOnlineDTO(
                    atr.getId(),
                    atr.getNombre(),
                    atr.getDescripcion(),
                    atr.getImagenUrl(),
                    atr.getTipo(),
                    atr.getEstado(),
                    atr.getCapacidadMaxima(),
                    atr.getDuracionMinutosBase(),
                    atr.getEdadMinima(),
                    atr.getEdadMaxima(),
                    disponible,
                    ttDTOs,
                    teDTOs,
                    atr.getTarifaMinuto(),
                    ocupacionActual,
                    cuposLibres,
                    horaProximoIngreso,
                    ingresoTexto,
                    porcentajeImpuesto
            ));
        }

        return resultado;
    }

    private Map<Long, Integer> obtenerOcupacionActiva(List<Long> atraccionIds) {
        Map<Long, Integer> ocupacion = new HashMap<>();
        if (sesionJuegoRepository == null || atraccionIds.isEmpty()) {
            return ocupacion;
        }
        List<Object[]> conteos = sesionJuegoRepository.countActivasPorAtraccionIds(
                atraccionIds, ESTADOS_SESION_ACTIVAS
        );
        if (conteos != null) {
            for (Object[] row : conteos) {
                if (row != null && row.length >= 2 && row[0] instanceof Long id && row[1] instanceof Number cnt) {
                    ocupacion.put(id, cnt.intValue());
                }
            }
        }
        return ocupacion;
    }

    private Map<Long, Atraccion> indexarAtraccionesPorId(List<Atraccion> atracciones) {
        Map<Long, Atraccion> map = new HashMap<>();
        for (Atraccion atr : atracciones) {
            if (atr.getId() != null) {
                map.put(atr.getId(), atr);
            }
        }
        return map;
    }

    private void cargarTarifasTiempo(
            List<Long> atraccionIds,
            Map<Long, Atraccion> atraccionesPorId,
            Map<Long, Integer> duracionesTarifaTiempo,
            Map<Long, List<TarifaTiempoResponseDTO>> tarifasTiempoPorAtraccion
    ) {
        List<TarifaTiempo> todasTarifasTiempo = tarifaTiempoRepository
                .findByAtraccionIdInAndActivoTrueOrderByDuracionMinutosAsc(atraccionIds);
        if (todasTarifasTiempo == null) {
            return;
        }
        for (TarifaTiempo tt : todasTarifasTiempo) {
            if (tt.getAtraccion() == null || tt.getAtraccion().getId() == null) continue;
            Long atrId = tt.getAtraccion().getId();
            Atraccion atr = atraccionesPorId.get(atrId);
            if (tt.getId() != null && tt.getDuracionMinutos() != null) {
                duracionesTarifaTiempo.put(tt.getId(), tt.getDuracionMinutos());
            }
            tarifasTiempoPorAtraccion
                    .computeIfAbsent(atrId, k -> new ArrayList<>())
                    .add(new TarifaTiempoResponseDTO(
                            tt.getId(),
                            atrId,
                            atr != null ? atr.getNombre() : tt.getAtraccion().getNombre(),
                            tt.getDuracionMinutos(),
                            tt.getPrecio(),
                            tt.getActivo(),
                            tt.getFechaCreacion()
                    ));
        }
    }

    private void cargarTarifasEvento(
            List<Long> atraccionIds,
            Map<Long, Atraccion> atraccionesPorId,
            Map<Long, List<TarifaEventoResponseDTO>> tarifasEventoPorAtraccion
    ) {
        List<TarifaEvento> todasTarifasEvento = tarifaEventoRepository
                .findByAtraccionIdInAndActivoTrueOrderByIntentosAsc(atraccionIds);
        if (todasTarifasEvento == null) {
            return;
        }
        for (TarifaEvento te : todasTarifasEvento) {
            if (te.getAtraccion() == null || te.getAtraccion().getId() == null) continue;
            Long atrId = te.getAtraccion().getId();
            Atraccion atr = atraccionesPorId.get(atrId);
            tarifasEventoPorAtraccion
                    .computeIfAbsent(atrId, k -> new ArrayList<>())
                    .add(new TarifaEventoResponseDTO(
                            te.getId(),
                            atrId,
                            atr != null ? atr.getNombre() : te.getAtraccion().getNombre(),
                            te.getIntentos(),
                            te.getPrecio(),
                            te.getActivo(),
                            te.getFechaCreacion()
                    ));
        }
    }

    private BigDecimal obtenerPorcentajeImpuesto() {
        ConfiguracionParque config = configuracionParqueRepository != null
                ? configuracionParqueRepository.findFirstByOrderByIdAsc().orElse(null)
                : null;
        return (config != null && Boolean.TRUE.equals(config.getAplicaImpuesto())
                && config.getPorcentajeImpuesto() != null)
                ? config.getPorcentajeImpuesto()
                : BigDecimal.ZERO;
    }
}
