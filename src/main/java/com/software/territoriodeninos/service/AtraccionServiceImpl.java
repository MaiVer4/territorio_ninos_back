package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.AtraccionRequestDTO;
import com.software.territoriodeninos.dto.AtraccionResponseDTO;
import com.software.territoriodeninos.dto.CatalogoAtraccionVentaDTO;
import com.software.territoriodeninos.dto.TarifaEventoResponseDTO;
import com.software.territoriodeninos.dto.TarifaTiempoResponseDTO;
import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.TarifaEvento;
import com.software.territoriodeninos.entity.TarifaTiempo;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.RecursoNoEncontradoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.AsignacionOperarioRepository;
import com.software.territoriodeninos.repository.AtraccionRepository;
import com.software.territoriodeninos.repository.ReporteAtraccionRepository;
import com.software.territoriodeninos.repository.SesionJuegoRepository;
import com.software.territoriodeninos.repository.TarifaEventoRepository;
import com.software.territoriodeninos.repository.TarifaTiempoRepository;
import com.software.territoriodeninos.util.EstadoAsignacion;
import com.software.territoriodeninos.util.EstadoAtraccion;
import com.software.territoriodeninos.util.EstadoReporteAtraccion;
import com.software.territoriodeninos.util.EstadoSesionJuego;
import com.software.territoriodeninos.util.ImagenUrlValidator;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.software.territoriodeninos.event.CatalogoInvalidadoEvent;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class AtraccionServiceImpl implements AtraccionService {

    private final AtraccionRepository atraccionRepository;
    private final AsignacionOperarioRepository asignacionRepository;
    private final TarifaTiempoRepository tarifaTiempoRepository;
    private final TarifaEventoRepository tarifaEventoRepository;
    private final SesionJuegoRepository sesionJuegoRepository;

    @Setter(onMethod_ = {@org.springframework.beans.factory.annotation.Autowired(required = false)})
    private EstimadorIngresoService estimadorIngresoService;

    @Setter(onMethod_ = {@org.springframework.beans.factory.annotation.Autowired(required = false)})
    private OperacionWebSocketPublisher webSocketPublisher;

    @Setter(onMethod_ = {@org.springframework.beans.factory.annotation.Autowired(required = false)})
    private ReporteAtraccionRepository reporteAtraccionRepository;

    @Setter(onMethod_ = {@org.springframework.beans.factory.annotation.Autowired(required = false)})
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    @Value("${app.catalogo.cache-ttl-ms:5000}")
    private long cacheTtlMs = 5000L;

    private static final String CATALOGO_CACHE_KEY = "CATALOGO_ACTIVO";
    private volatile Cache<String, List<CatalogoAtraccionVentaDTO>> catalogoCache = construirCache(5000L);

    @PostConstruct
    void initCache() {
        this.catalogoCache = construirCache(this.cacheTtlMs);
    }

    public void setCacheTtlMs(long cacheTtlMs) {
        this.cacheTtlMs = cacheTtlMs;
        this.catalogoCache = construirCache(cacheTtlMs);
    }

    private static Cache<String, List<CatalogoAtraccionVentaDTO>> construirCache(long ttlMs) {
        return Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMillis(Math.max(100L, ttlMs)))
                .maximumSize(4)
                .build();
    }

    @Override
    public AtraccionResponseDTO crear(AtraccionRequestDTO request) {
        validarRangoEdades(request);
        if (atraccionRepository.existsByNombreIgnoreCase(request.nombre())) {
            throw new ConflictoException("Ya existe una atracción con el nombre: " + request.nombre());
        }

        Atraccion.AtraccionBuilder builder = Atraccion.builder()
                .nombre(request.nombre())
                .descripcion(request.descripcion())
                .tarifaMinuto(request.tarifaMinuto());

        aplicarAtributosOpcionales(builder, request);

        Atraccion guardada = atraccionRepository.save(builder.build());
        publicarInvalidacionCatalogo("CREACION_ATRACCION");
        log.info("Atracción creada: {}", guardada.getNombre());
        return mapToDTO(guardada);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AtraccionResponseDTO> obtenerTodas() {
        return obtenerTodas(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AtraccionResponseDTO> obtenerTodas(boolean incluirInactivas) {
        List<Atraccion> atracciones;
        if (incluirInactivas) {
            validarPermisoIncluirInactivas();
            atracciones = atraccionRepository.findAllByOrderByNombreAsc();
        } else {
            atracciones = atraccionRepository.findByEstadoNotOrderByNombreAsc(EstadoAtraccion.INACTIVO);
        }
        return mapListToDTO(atracciones);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AtraccionResponseDTO> obtenerActivas() {
        List<Atraccion> atracciones = atraccionRepository.findByEstado(EstadoAtraccion.ACTIVO);
        return mapListToDTO(atracciones);
    }

    @Override
    @Transactional(readOnly = true)
    public AtraccionResponseDTO obtenerPorId(Long id) {
        Atraccion atraccion = findAtraccionById(id);
        return mapSingleToDTO(atraccion);
    }

    @Override
    public AtraccionResponseDTO actualizar(Long id, AtraccionRequestDTO request) {
        validarRangoEdades(request);
        Atraccion atraccion = findAtraccionById(id);

        if (!atraccion.getNombre().equalsIgnoreCase(request.nombre()) &&
                atraccionRepository.existsByNombreIgnoreCase(request.nombre())) {
            throw new ConflictoException("Ya existe otra atracción con el nombre: " + request.nombre());
        }

        atraccion.setNombre(request.nombre());
        atraccion.setDescripcion(request.descripcion());
        atraccion.setTarifaMinuto(request.tarifaMinuto());

        aplicarAtributosOpcionales(atraccion, request);

        publicarInvalidacionCatalogo("ACTUALIZACION_ATRACCION");
        log.info("Atracción actualizada: {}", atraccion.getNombre());
        return mapSingleToDTO(atraccion);
    }

    @Override
    public AtraccionResponseDTO cambiarEstado(Long id, String nuevoEstado) {
        Atraccion atraccion = findAtraccionById(id);

        try {
            EstadoAtraccion estado = EstadoAtraccion.fromString(nuevoEstado);
            validarPermisoTransicionEstado(estado);
            atraccion.setEstado(estado);
            final Long atraccionId = atraccion.getId();
            final String atraccionNombre = atraccion.getNombre();
            final String estadoNombre = estado.name();
            publicarInvalidacionCatalogo("CAMBIO_ESTADO_ATRACCION");
            ejecutarDespuesDeCommit(() -> {
                if (webSocketPublisher != null) {
                    webSocketPublisher.publicarCambioEstadoAtraccion(atraccionId, atraccionNombre, estadoNombre);
                }
            });
            log.info("Estado de atracción {} cambiado a {}", atraccion.getNombre(), estado);
        } catch (IllegalArgumentException e) {
            throw new ConflictoException("Estado de atracción inválido: " + nuevoEstado);
        }

        return mapSingleToDTO(atraccion);
    }

    @Override
    public void eliminar(Long id) {
        Atraccion atraccion = findAtraccionById(id);
        verificarSinOperariosActivos(atraccion);

        atraccion.setEstado(EstadoAtraccion.INACTIVO);
        final Long atraccionId = atraccion.getId();
        final String atraccionNombre = atraccion.getNombre();
        publicarInvalidacionCatalogo("ELIMINACION_ATRACCION");
        ejecutarDespuesDeCommit(() -> {
            if (webSocketPublisher != null) {
                webSocketPublisher.publicarCambioEstadoAtraccion(atraccionId, atraccionNombre, EstadoAtraccion.INACTIVO.name());
            }
        });
        log.info("Atracción {} marcada como inactiva", atraccion.getNombre());
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<CatalogoAtraccionVentaDTO> obtenerCatalogoVenta() {
        List<CatalogoAtraccionVentaDTO> cached = catalogoCache.getIfPresent(CATALOGO_CACHE_KEY);
        if (cached != null) {
            return cached;
        }
        return catalogoCache.get(CATALOGO_CACHE_KEY, k -> {
            if (transactionManager == null) {
                return construirCatalogoVenta();
            }
            TransactionTemplate readTx = new TransactionTemplate(transactionManager);
            readTx.setReadOnly(true);
            return readTx.execute(status -> construirCatalogoVenta());
        });
    }

    private List<CatalogoAtraccionVentaDTO> construirCatalogoVenta() {
        // 1. Atracciones activas y fuera de servicio ordenadas por nombre (visible pero bloqueada en POS)
        List<Atraccion> atraccionesActivas = atraccionRepository.findByEstadoInOrderByNombreAsc(
                List.of(EstadoAtraccion.ACTIVO, EstadoAtraccion.FUERA_DE_SERVICIO)
        );
        if (atraccionesActivas.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> atraccionIds = atraccionesActivas.stream().map(Atraccion::getId).toList();

        // 2. Batch query: Tarifas de tiempo activas ordenadas por duracionMinutos ASC
        List<TarifaTiempo> tarifasTiempo = tarifaTiempoRepository
                .findByAtraccionIdInAndActivoTrueOrderByDuracionMinutosAsc(atraccionIds);
        Map<Long, List<TarifaTiempoResponseDTO>> tarifasTiempoPorAtraccion = tarifasTiempo.stream()
                .collect(Collectors.groupingBy(
                        t -> t.getAtraccion().getId(),
                        Collectors.mapping(this::mapTarifaTiempoToDTO, Collectors.toList())
                ));

        // 3. Batch query: Tarifas de evento activas ordenadas por intentos ASC
        List<TarifaEvento> tarifasEvento = tarifaEventoRepository
                .findByAtraccionIdInAndActivoTrueOrderByIntentosAsc(atraccionIds);
        Map<Long, List<TarifaEventoResponseDTO>> tarifasEventoPorAtraccion = tarifasEvento.stream()
                .collect(Collectors.groupingBy(
                        t -> t.getAtraccion().getId(),
                        Collectors.mapping(this::mapTarifaEventoToDTO, Collectors.toList())
                ));

        // 4. Batch query: Atracciones con operario activo asignado
        Set<Long> atraccionesConOperario = asignacionRepository
                .findAtraccionIdsConAsignacionEnEstado(atraccionIds, EstadoAsignacion.ACTIVA);

        // 5. Batch query: Ocupación real = sesiones EN_CURSO/PAUSADA (fuente única de aforo)
        Map<Long, Integer> ocupacionPorAtraccion = obtenerOcupacionActivaPorAtraccion(atraccionesActivas);

        // 6. Batch query: Estimación de próximo ingreso para atracciones llenas
        Map<Long, Integer> duracionesTarifaTiempo = tarifasTiempo.stream()
                .filter(t -> t.getId() != null && t.getDuracionMinutos() != null)
                .collect(Collectors.toMap(TarifaTiempo::getId, TarifaTiempo::getDuracionMinutos, (a, b) -> a));
        Map<Long, java.time.LocalDateTime> proximosIngresos = estimadorIngresoService != null
                ? estimadorIngresoService.estimarProximoIngresoBatch(atraccionesActivas, java.time.LocalDateTime.now(), duracionesTarifaTiempo)
                : Collections.emptyMap();

        // 7. Ensamblar DTOs con cálculo de aforo disponible en tiempo real
        return atraccionesActivas.stream().map(atraccion -> {
            Long id = atraccion.getId();
            List<TarifaTiempoResponseDTO> tt = tarifasTiempoPorAtraccion.getOrDefault(id, Collections.emptyList());
            List<TarifaEventoResponseDTO> te = tarifasEventoPorAtraccion.getOrDefault(id, Collections.emptyList());
            boolean tieneOperario = atraccionesConOperario.contains(id);

            int capacidad = atraccion.getCapacidadMaxima() != null ? atraccion.getCapacidadMaxima() : 1;
            int ocupacionActual = ocupacionPorAtraccion.getOrDefault(id, 0);
            int aforoDisponible = Math.max(0, capacidad - ocupacionActual);
            java.time.LocalDateTime proximoIngreso = proximosIngresos != null ? proximosIngresos.get(id) : null;

            return new CatalogoAtraccionVentaDTO(
                    id,
                    atraccion.getNombre(),
                    atraccion.getDescripcion(),
                    atraccion.getTipo() != null ? atraccion.getTipo().name() : "TEMPORIZADA",
                    atraccion.getEstado() != null ? atraccion.getEstado().name() : "ACTIVO",
                    atraccion.getTarifaMinuto(),
                    atraccion.getDuracionMinutosBase(),
                    atraccion.getToleranciaMinutos(),
                    atraccion.getCaidasLimite(),
                    capacidad,
                    ocupacionActual,
                    aforoDisponible,
                    tieneOperario,
                    tt,
                    te,
                    proximoIngreso,
                    com.software.territoriodeninos.util.IngresoTextoFormatter.texto(proximoIngreso, atraccion.getTipo()),
                    atraccion.getImagenUrl()
            );
        }).toList();
    }

    @Override
    public void invalidarCacheCatalogo() {
        catalogoCache.invalidateAll();
        log.debug("Caché de catálogo de ventas invalidada");
    }

    private void publicarInvalidacionCatalogo(String motivo) {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new CatalogoInvalidadoEvent(motivo));
        } else {
            ejecutarDespuesDeCommit(this::invalidarCacheCatalogo);
        }
    }

    // --- Métodos Privados Auxiliares ---

    private void validarPermisoIncluirInactivas() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getAuthorities() == null) {
            return;
        }
        boolean esAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMINISTRADOR".equals(a.getAuthority()));
        if (!esAdmin) {
            throw new AccessDeniedException("Solo el rol ADMINISTRADOR puede listar atracciones inactivas.");
        }
    }

    private void validarPermisoTransicionEstado(EstadoAtraccion nuevoEstado) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getAuthorities() == null) {
            return;
        }
        boolean esAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMINISTRADOR".equals(a.getAuthority()));
        boolean esCoordinador = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_COORDINADOR".equals(a.getAuthority()));
        if (!esAdmin && esCoordinador
                && nuevoEstado != EstadoAtraccion.ACTIVO
                && nuevoEstado != EstadoAtraccion.FUERA_DE_SERVICIO) {
            throw new AccessDeniedException(
                    "El rol COORDINADOR solo puede cambiar el estado entre ACTIVO y FUERA_DE_SERVICIO."
            );
        }
    }

    private void ejecutarDespuesDeCommit(Runnable accion) {
        com.software.territoriodeninos.util.TransaccionUtil.ejecutarDespuesDeCommit(accion);
    }

    private void verificarSinOperariosActivos(Atraccion atraccion) {
        if (asignacionRepository.existsByAtraccionIdAndEstado(atraccion.getId(), EstadoAsignacion.ACTIVA)) {
            throw new ConflictoException("La atracción '" + atraccion.getNombre()
                    + "' tiene operarios asignados. Reasígnelos o finalice sus asignaciones primero.");
        }
    }

    private Atraccion findAtraccionById(Long id) {
        return atraccionRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Atracción no encontrada con ID: " + id));
    }

    private void validarRangoEdades(AtraccionRequestDTO request) {
        if (request != null && request.edadMinima() != null && request.edadMaxima() != null
                && request.edadMinima() > request.edadMaxima()) {
            throw new ReglaNegocioException(
                    "La edad mínima (" + request.edadMinima() + ") no puede ser mayor que la edad máxima (" + request.edadMaxima() + ")."
            );
        }
    }

    private void aplicarAtributosOpcionales(Atraccion.AtraccionBuilder builder, AtraccionRequestDTO request) {
        if (request.tipo() != null) builder.tipo(request.tipo());
        if (request.capacidadMaxima() != null) builder.capacidadMaxima(request.capacidadMaxima());
        if (request.duracionMinutosBase() != null) builder.duracionMinutosBase(request.duracionMinutosBase());
        if (request.toleranciaMinutos() != null) builder.toleranciaMinutos(request.toleranciaMinutos());
        if (request.caidasLimite() != null) builder.caidasLimite(request.caidasLimite());
        if (request.edadMinima() != null) builder.edadMinima(request.edadMinima());
        if (request.edadMaxima() != null) builder.edadMaxima(request.edadMaxima());
        if (request.imagenUrl() != null) builder.imagenUrl(normalizarImagenUrl(request.imagenUrl()));
    }

    private void aplicarAtributosOpcionales(Atraccion atraccion, AtraccionRequestDTO request) {
        if (request.tipo() != null) atraccion.setTipo(request.tipo());
        if (request.capacidadMaxima() != null) atraccion.setCapacidadMaxima(request.capacidadMaxima());
        if (request.duracionMinutosBase() != null) atraccion.setDuracionMinutosBase(request.duracionMinutosBase());
        if (request.toleranciaMinutos() != null) atraccion.setToleranciaMinutos(request.toleranciaMinutos());
        if (request.caidasLimite() != null) atraccion.setCaidasLimite(request.caidasLimite());
        atraccion.setEdadMinima(request.edadMinima());
        atraccion.setEdadMaxima(request.edadMaxima());
        atraccion.setImagenUrl(normalizarImagenUrl(request.imagenUrl()));
    }

    private String normalizarImagenUrl(String imagenUrl) {
        return ImagenUrlValidator.normalizarYValidar(imagenUrl);
    }

    private List<Long> extraerIds(List<Atraccion> atracciones) {
        if (atracciones == null || atracciones.isEmpty()) {
            return Collections.emptyList();
        }
        return atracciones.stream()
                .map(Atraccion::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    private Map<Long, Integer> obtenerOcupacionActivaPorAtraccion(List<Atraccion> atracciones) {
        List<Long> ids = extraerIds(atracciones);
        if (sesionJuegoRepository == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Object[]> rows = sesionJuegoRepository.countActivasPorAtraccionIds(
                ids,
                List.of(EstadoSesionJuego.EN_CURSO, EstadoSesionJuego.PAUSADA)
        );
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Integer> result = new HashMap<>();
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] instanceof Long atrId && row[1] instanceof Number count) {
                result.put(atrId, count.intValue());
            }
        }
        return result;
    }

    private Set<Long> obtenerAtraccionesConOperario(List<Atraccion> atracciones) {
        List<Long> ids = extraerIds(atracciones);
        if (asignacionRepository == null || ids.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> res = asignacionRepository.findAtraccionIdsConAsignacionEnEstado(ids, EstadoAsignacion.ACTIVA);
        return res != null ? res : Collections.emptySet();
    }

    private Map<Long, Long> obtenerReportesAbiertosPorAtraccion(List<Atraccion> atracciones) {
        List<Long> ids = extraerIds(atracciones);
        if (reporteAtraccionRepository == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Object[]> rows = reporteAtraccionRepository.countPendientesPorAtraccionIds(ids, EstadoReporteAtraccion.RESUELTO);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] instanceof Long atrId && row[1] instanceof Number count) {
                result.put(atrId, count.longValue());
            }
        }
        return result;
    }

    private List<AtraccionResponseDTO> mapListToDTO(List<Atraccion> atracciones) {
        if (atracciones == null || atracciones.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Integer> ocupacionPorAtraccion = obtenerOcupacionActivaPorAtraccion(atracciones);
        Set<Long> conOperario = obtenerAtraccionesConOperario(atracciones);
        Map<Long, Long> reportesAbiertos = obtenerReportesAbiertosPorAtraccion(atracciones);
        return atracciones.stream()
                .map(a -> mapToDTO(
                        a,
                        ocupacionPorAtraccion.getOrDefault(a.getId(), 0),
                        a.getId() != null && conOperario.contains(a.getId()),
                        reportesAbiertos.getOrDefault(a.getId(), 0L)
                ))
                .toList();
    }

    private AtraccionResponseDTO mapSingleToDTO(Atraccion atraccion) {
        return mapListToDTO(List.of(atraccion)).get(0);
    }

    private AtraccionResponseDTO mapToDTO(Atraccion atraccion) {
        return mapToDTO(atraccion, 0, false, 0L);
    }

    private AtraccionResponseDTO mapToDTO(Atraccion atraccion, Integer ocupacionActiva, boolean tieneOperarioAsignado, long reportesAbiertos) {
        return new AtraccionResponseDTO(
                atraccion.getId(),
                atraccion.getNombre(),
                atraccion.getDescripcion(),
                atraccion.getTarifaMinuto(),
                atraccion.getEstado() != null ? atraccion.getEstado().name() : "ACTIVO",
                atraccion.getFechaCreacion(),
                atraccion.getTipo() != null ? atraccion.getTipo().name() : "TEMPORIZADA",
                atraccion.getCapacidadMaxima(),
                atraccion.getDuracionMinutosBase(),
                atraccion.getToleranciaMinutos(),
                atraccion.getCaidasLimite(),
                atraccion.getEdadMinima(),
                atraccion.getEdadMaxima(),
                ocupacionActiva != null ? ocupacionActiva : 0,
                atraccion.getImagenUrl(),
                tieneOperarioAsignado,
                reportesAbiertos
        );
    }

    private TarifaTiempoResponseDTO mapTarifaTiempoToDTO(TarifaTiempo tarifa) {
        return new TarifaTiempoResponseDTO(
                tarifa.getId(),
                tarifa.getAtraccion().getId(),
                tarifa.getAtraccion().getNombre(),
                tarifa.getDuracionMinutos(),
                tarifa.getPrecio(),
                tarifa.getActivo(),
                tarifa.getFechaCreacion()
        );
    }

    private TarifaEventoResponseDTO mapTarifaEventoToDTO(TarifaEvento tarifa) {
        return new TarifaEventoResponseDTO(
                tarifa.getId(),
                tarifa.getAtraccion().getId(),
                tarifa.getAtraccion().getNombre(),
                tarifa.getIntentos(),
                tarifa.getPrecio(),
                tarifa.getActivo(),
                tarifa.getFechaCreacion()
        );
    }
}
