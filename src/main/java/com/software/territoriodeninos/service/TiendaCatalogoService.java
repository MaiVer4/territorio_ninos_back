package com.software.territoriodeninos.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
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
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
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
    private static final String CATALOGO_PUBLICO_KEY = "CATALOGO_PUBLICO";

    private final AtraccionRepository atraccionRepository;
    private final TarifaTiempoRepository tarifaTiempoRepository;
    private final TarifaEventoRepository tarifaEventoRepository;
    private final ConfiguracionParqueRepository configuracionParqueRepository;
    private final SesionJuegoRepository sesionJuegoRepository;
    private final EstimadorIngresoService estimadorIngresoService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    @Value("${app.catalogo.cache-ttl-ms:5000}")
    private long cacheTtlMs = 5000L;

    private volatile Cache<String, List<CatalogoAtraccionOnlineDTO>> catalogoCache = construirCache(5000L);

    @PostConstruct
    void initCache() {
        this.catalogoCache = construirCache(this.cacheTtlMs);
    }

    private static Cache<String, List<CatalogoAtraccionOnlineDTO>> construirCache(long ttlMs) {
        return Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMillis(Math.max(100L, ttlMs)))
                .maximumSize(4)
                .build();
    }

    public void invalidarCache() {
        catalogoCache.invalidateAll();
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<CatalogoAtraccionOnlineDTO> obtenerCatalogoPublico() {
        List<CatalogoAtraccionOnlineDTO> cached = catalogoCache.getIfPresent(CATALOGO_PUBLICO_KEY);
        if (cached != null) {
            return cached;
        }
        return catalogoCache.get(CATALOGO_PUBLICO_KEY, k -> {
            if (transactionManager == null) {
                return construirCatalogoPublico();
            }
            TransactionTemplate readTx = new TransactionTemplate(transactionManager);
            readTx.setReadOnly(true);
            return readTx.execute(status -> construirCatalogoPublico());
        });
    }

    private List<CatalogoAtraccionOnlineDTO> construirCatalogoPublico() {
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
