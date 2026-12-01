package com.software.territoriodeninos.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.software.territoriodeninos.dto.TarifaEventoResponseDTO;
import com.software.territoriodeninos.dto.TarifaTiempoResponseDTO;
import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.entity.*;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.RecursoNoEncontradoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.*;
import com.software.territoriodeninos.util.*;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class TiendaServiceImpl implements TiendaService {

    private static final List<EstadoTicket> ESTADOS_TICKET_ACTIVOS =
            List.of(EstadoTicket.PAGADO, EstadoTicket.EN_USO, EstadoTicket.PAUSADO);

    private final AtraccionRepository atraccionRepository;
    private final TarifaTiempoRepository tarifaTiempoRepository;
    private final TarifaEventoRepository tarifaEventoRepository;
    private final ClienteRepository clienteRepository;
    private final MenorRepository menorRepository;
    private final VentaRepository ventaRepository;
    private final DetalleVentaRepository detalleVentaRepository;
    private final TicketRepository ticketRepository;
    private final AuditoriaTicketRepository auditoriaTicketRepository;
    private final ConfiguracionParqueRepository configuracionParqueRepository;
    private final EmailService emailService;
    private final SesionJuegoRepository sesionJuegoRepository;
    private final EstimadorIngresoService estimadorIngresoService;
    private final AtraccionService atraccionService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private UUIDGeneratorService uuidGeneratorService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TarifaResolucionService tarifaResolucionService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private ObjectMapper objectMapper;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TiendaWebhookHelper tiendaWebhookHelper;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TiendaCatalogoService tiendaCatalogoService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    private final TiendaWebhookHelper webhookHelperFallback = new TiendaWebhookHelper();

    private TiendaWebhookHelper resolverWebhookHelper() {
        return tiendaWebhookHelper != null ? tiendaWebhookHelper : webhookHelperFallback;
    }

    private TiendaCatalogoService resolverCatalogoService() {
        return tiendaCatalogoService != null
                ? tiendaCatalogoService
                : new TiendaCatalogoService(
                        atraccionRepository,
                        tarifaTiempoRepository,
                        tarifaEventoRepository,
                        configuracionParqueRepository,
                        sesionJuegoRepository,
                        estimadorIngresoService
                );
    }

    @Setter
    @Value("${app.tienda.pago-simulado-habilitado:false}")
    private boolean pagoSimuladoHabilitado = true;

    @Setter
    @Value("${app.tienda.webhook-secret:}")
    private String webhookSecret = "";

    @Override
    @Transactional(readOnly = true)
    public List<CatalogoAtraccionOnlineDTO> obtenerCatalogoPublico() {
        return resolverCatalogoService().obtenerCatalogoPublico();
    }

    private TarifaResolucionService resolverTarifa() {
        return tarifaResolucionService != null ? tarifaResolucionService : new TarifaResolucionService();
    }

    private static final long WEBHOOK_MAX_DRIFT_SECONDS = 300L;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CompraOnlineResponseDTO procesarCompraOnline(CompraOnlineRequestDTO request, String idempotencyKey) {
        // 1. Protección Honeypot contra bots y spam
        if (request.website() != null && !request.website().isBlank()) {
            log.warn("Honeypot activado en compra online para documento {}", request.documento());
            throw new ReglaNegocioException("La solicitud no pudo ser procesada.");
        }

        if (request.items() == null || request.items().isEmpty()) {
            throw new ReglaNegocioException("El carrito de compras no contiene boletos.");
        }

        if (!MetodoPago.esHabilitadoOnline(request.metodoPago())) {
            throw new ReglaNegocioException("El método de pago '" + request.metodoPago() + "' no está habilitado para compras online.");
        }

        String idempotencyLimpia = IdempotencyUtil.validarYNormalizarClave(idempotencyKey);
        String fingerprint = idempotencyLimpia != null ? calcularFingerprintCompra(request) : null;

        if (idempotencyLimpia != null) {
            Optional<CompraOnlineResponseDTO> existente = buscarRespuestaIdempotenteSiValida(idempotencyLimpia, fingerprint);
            if (existente.isPresent()) {
                return existente.get();
            }
        }

        if (transactionManager == null) {
            return ejecutarCompraOnlineTx(request, idempotencyLimpia, fingerprint);
        }

        try {
            TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
            return writeTx.execute(status -> ejecutarCompraOnlineTx(request, idempotencyLimpia, fingerprint));
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyLimpia != null) {
                TransactionTemplate readTx = new TransactionTemplate(transactionManager);
                readTx.setReadOnly(true);
                Optional<CompraOnlineResponseDTO> recuperada = readTx.execute(
                        status -> buscarRespuestaIdempotenteSiValida(idempotencyLimpia, fingerprint)
                );
                if (recuperada != null && recuperada.isPresent()) {
                    return recuperada.get();
                }
            }
            throw ex;
        }
    }

    private Optional<CompraOnlineResponseDTO> buscarRespuestaIdempotenteSiValida(String idempotencyLimpia, String fingerprint) {
        Optional<Venta> ventaIdempotente = ventaRepository.findByIdempotencyKey(idempotencyLimpia);
        if (ventaIdempotente.isEmpty()) {
            return Optional.empty();
        }
        Venta existente = ventaIdempotente.get();
        if (!IdempotencyUtil.coincideFingerprint(existente.getIdempotencyFingerprint(), fingerprint)) {
            throw new ConflictoException("La cabecera Idempotency-Key ya fue utilizada para otra solicitud.");
        }
        return Optional.of(construirRespuestaDesdeVentaExistente(existente, null));
    }

    private String calcularFingerprintCompra(CompraOnlineRequestDTO request) {
        String itemsCanonicos = request.items().stream()
                .map(i -> String.join("|",
                        String.valueOf(i.atraccionId()),
                        String.valueOf(i.tarifaTiempoId()),
                        String.valueOf(i.tarifaEventoId()),
                        i.menorNombre() != null ? i.menorNombre().trim().toLowerCase(Locale.ROOT) : "",
                        String.valueOf(i.menorEdad()),
                        String.valueOf(i.cantidad())
                ))
                .sorted()
                .collect(java.util.stream.Collectors.joining(";"));
        return IdempotencyUtil.calcularFingerprint(
                request.documento() != null ? request.documento().trim() : "",
                request.correo() != null ? request.correo().trim().toLowerCase(Locale.ROOT) : "",
                request.metodoPago() != null ? request.metodoPago().name() : "",
                itemsCanonicos
        );
    }

    protected CompraOnlineResponseDTO ejecutarCompraOnlineTx(
            CompraOnlineRequestDTO request,
            String idempotencyLimpia,
            String fingerprint
    ) {

        // 2. Localizar o registrar cliente (sin exponer PII ni asociar menores si el correo difiere)
        String doc = request.documento().trim();
        String correoSolicitud = request.correo().trim().toLowerCase();
        String nombresRaw = request.nombres().trim();
        String apellidosRaw = (request.apellidos() != null && !request.apellidos().isBlank())
                ? request.apellidos().trim()
                : "";
        if (apellidosRaw.isEmpty()) {
            int idx = nombresRaw.lastIndexOf(' ');
            if (idx > 0) {
                apellidosRaw = nombresRaw.substring(idx + 1).trim();
                nombresRaw = nombresRaw.substring(0, idx).trim();
            } else {
                apellidosRaw = "-";
            }
        }
        final String nombresFinal = nombresRaw;
        final String apellidosFinal = apellidosRaw;

        Optional<Cliente> clienteOpt = clienteRepository.findByNumeroDocumento(doc);
        boolean clienteExistia = clienteOpt.isPresent();
        Cliente cliente = clienteOpt.orElseGet(() -> {
            Cliente nuevo = Cliente.builder()
                    .numeroDocumento(doc)
                    .nombres(nombresFinal)
                    .apellidos(apellidosFinal)
                    .telefono(request.telefono().trim())
                    .correo(correoSolicitud)
                    .fechaRegistro(LocalDateTime.now())
                    .build();
            return clienteRepository.save(nuevo);
        });

        boolean correoCoincide = !clienteExistia
                || (cliente.getCorreo() != null && cliente.getCorreo().equalsIgnoreCase(correoSolicitud));
        String nombreClienteRespuesta = correoCoincide
                ? (cliente.getNombres() + " " + cliente.getApellidos())
                : (nombresFinal + " " + apellidosFinal);

        // 3. Obtener configuración de impuestos
        ConfiguracionParque config = configuracionParqueRepository.findFirstByOrderByIdAsc().orElse(null);
        BigDecimal porcentajeImpuesto = (config != null && Boolean.TRUE.equals(config.getAplicaImpuesto()) && config.getPorcentajeImpuesto() != null)
                ? config.getPorcentajeImpuesto()
                : BigDecimal.ZERO;

        // 4. Pre-carga en lote y validación de cada ítem
        Set<Long> atraccionIdsBatch = new LinkedHashSet<>();
        Set<Long> tarifaTiempoIdsBatch = new LinkedHashSet<>();
        Set<Long> tarifaEventoIdsBatch = new LinkedHashSet<>();
        for (ItemCompraOnlineDTO item : request.items()) {
            if (item.atraccionId() != null) atraccionIdsBatch.add(item.atraccionId());
            if (item.tarifaTiempoId() != null) tarifaTiempoIdsBatch.add(item.tarifaTiempoId());
            if (item.tarifaEventoId() != null) tarifaEventoIdsBatch.add(item.tarifaEventoId());
        }
        Map<Long, Atraccion> atraccionesBatch = new HashMap<>();
        atraccionRepository.findAllById(atraccionIdsBatch).forEach(a -> {
            if (a != null && a.getId() != null) atraccionesBatch.put(a.getId(), a);
        });
        Map<Long, TarifaTiempo> tarifasTiempoBatch = new HashMap<>();
        if (!tarifaTiempoIdsBatch.isEmpty()) {
            tarifaTiempoRepository.findAllById(tarifaTiempoIdsBatch).forEach(t -> {
                if (t != null && t.getId() != null) tarifasTiempoBatch.put(t.getId(), t);
            });
        }
        Map<Long, TarifaEvento> tarifasEventoBatch = new HashMap<>();
        if (!tarifaEventoIdsBatch.isEmpty()) {
            tarifaEventoRepository.findAllById(tarifaEventoIdsBatch).forEach(t -> {
                if (t != null && t.getId() != null) tarifasEventoBatch.put(t.getId(), t);
            });
        }

        BigDecimal subtotalAcumulado = BigDecimal.ZERO;

        List<ItemProcesado> itemsProcesados = new ArrayList<>();

        for (ItemCompraOnlineDTO item : request.items()) {
            Atraccion atraccion = atraccionesBatch.containsKey(item.atraccionId())
                    ? atraccionesBatch.get(item.atraccionId())
                    : atraccionRepository.findById(item.atraccionId())
                            .orElseThrow(() -> new RecursoNoEncontradoException("Atracción con ID " + item.atraccionId() + " no encontrada"));

            if (atraccion.getEstado() != EstadoAtraccion.ACTIVO) {
                throw new ReglaNegocioException("La atracción '" + atraccion.getNombre() + "' no se encuentra disponible para venta.");
            }

            if (item.menorEdad() == null || item.menorEdad() < 1 || item.menorEdad() > 17) {
                throw new ReglaNegocioException("La edad del niño debe estar entre 1 y 17 años.");
            }
            if (atraccion.getEdadMinima() != null && item.menorEdad() < atraccion.getEdadMinima()) {
                throw new ReglaNegocioException("El niño '" + item.menorNombre() + "' (" + item.menorEdad() +
                        " años) no cumple con la edad mínima (" + atraccion.getEdadMinima() + " años) para '" + atraccion.getNombre() + "'.");
            }
            if (atraccion.getEdadMaxima() != null && item.menorEdad() > atraccion.getEdadMaxima()) {
                throw new ReglaNegocioException("El niño '" + item.menorNombre() + "' (" + item.menorEdad() +
                        " años) supera la edad máxima permitida (" + atraccion.getEdadMaxima() + " años) para '" + atraccion.getNombre() + "'.");
            }

            String nombreMenor = item.menorNombre().trim();
            Menor menor = null;
            if (correoCoincide) {
                menor = menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(cliente.getId(), nombreMenor)
                        .orElseGet(() -> {
                            Menor m = Menor.builder()
                                    .cliente(cliente)
                                    .nombreCompleto(nombreMenor)
                                    .edad(item.menorEdad())
                                    .fechaRegistro(LocalDateTime.now())
                                    .build();
                            return menorRepository.save(m);
                        });
            }

            if (item.tarifaTiempoId() != null && item.tarifaEventoId() != null) {
                throw new ReglaNegocioException("Cada ítem debe especificar únicamente una tarifa de tiempo o de evento.");
            }

            BigDecimal precioUnitario;
            String modalidadTexto;
            TipoTarifa tipoTarifa;
            int duracionBase = resolverTarifa().resolverDuracionBase(atraccion);
            int duracionItem = duracionBase;

            if (item.tarifaTiempoId() != null) {
                TarifaTiempo tt = tarifasTiempoBatch.containsKey(item.tarifaTiempoId())
                        ? tarifasTiempoBatch.get(item.tarifaTiempoId())
                        : tarifaTiempoRepository.findById(item.tarifaTiempoId())
                                .orElseThrow(() -> new RecursoNoEncontradoException("Tarifa de tiempo con ID " + item.tarifaTiempoId() + " no encontrada"));
                if (!Boolean.TRUE.equals(tt.getActivo())
                        || tt.getAtraccion() == null
                        || !atraccion.getId().equals(tt.getAtraccion().getId())) {
                    throw new ReglaNegocioException("La tarifa de tiempo seleccionada no pertenece a la atracción '" + atraccion.getNombre() + "' o no está activa.");
                }
                precioUnitario = tt.getPrecio();
                modalidadTexto = tt.getDuracionMinutos() + " min";
                tipoTarifa = TipoTarifa.TIEMPO;
                if (tt.getDuracionMinutos() != null && tt.getDuracionMinutos() > 0) {
                    duracionItem = tt.getDuracionMinutos();
                }
            } else if (item.tarifaEventoId() != null) {
                TarifaEvento te = tarifasEventoBatch.containsKey(item.tarifaEventoId())
                        ? tarifasEventoBatch.get(item.tarifaEventoId())
                        : tarifaEventoRepository.findById(item.tarifaEventoId())
                                .orElseThrow(() -> new RecursoNoEncontradoException("Tarifa de evento con ID " + item.tarifaEventoId() + " no encontrada"));
                if (!Boolean.TRUE.equals(te.getActivo())
                        || te.getAtraccion() == null
                        || !atraccion.getId().equals(te.getAtraccion().getId())) {
                    throw new ReglaNegocioException("La tarifa de evento seleccionada no pertenece a la atracción '" + atraccion.getNombre() + "' o no está activa.");
                }
                precioUnitario = te.getPrecio();
                modalidadTexto = te.getIntentos() + " caídas";
                tipoTarifa = TipoTarifa.EVENTO;
            } else {
                precioUnitario = resolverTarifa().calcularPrecioMinutoBase(atraccion);
                modalidadTexto = duracionBase + " min (Base)";
                tipoTarifa = TipoTarifa.MINUTO_BASE;
            }

            BigDecimal subtotalLinea = precioUnitario.multiply(BigDecimal.valueOf(item.cantidad())).setScale(2, RoundingMode.HALF_UP);
            subtotalAcumulado = subtotalAcumulado.add(subtotalLinea);

            itemsProcesados.add(new ItemProcesado(
                    atraccion,
                    menor,
                    nombreMenor,
                    item.menorEdad(),
                    tipoTarifa,
                    item.tarifaTiempoId(),
                    item.tarifaEventoId(),
                    modalidadTexto,
                    precioUnitario,
                    item.cantidad(),
                    duracionItem
            ));
        }

        // Política fiscal unificada: IVA incluido en el precio publicado del catálogo
        VentaCalculoServiceImpl.DesgloseFiscal desglose =
                VentaCalculoServiceImpl.calcularDesgloseIvaIncluido(subtotalAcumulado, porcentajeImpuesto);
        BigDecimal baseGravable = desglose.baseGravable();
        BigDecimal impuestos = desglose.impuestos();
        BigDecimal total = desglose.totalNeto();

        EstadoVenta estadoInicial = pagoSimuladoHabilitado ? EstadoVenta.PAGADO : EstadoVenta.PENDIENTE;
        boolean congelarVenta = pagoSimuladoHabilitado;

        // 5. Persistir la Venta Online
        String codigoOrden = generarCodigoOrdenUnico();
        Venta venta = Venta.builder()
                .cliente(cliente)
                .turnoCaja(null)
                .canalVenta(CanalVenta.ONLINE)
                .codigoOrden(codigoOrden)
                .idempotencyKey(idempotencyLimpia)
                .idempotencyFingerprint(fingerprint)
                .subtotal(baseGravable)
                .descuento(BigDecimal.ZERO)
                .impuestos(impuestos)
                .montoTotal(total)
                .montoRecibido(pagoSimuladoHabilitado ? total : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .cambio(BigDecimal.ZERO)
                .metodoPago(request.metodoPago())
                .estadoVenta(estadoInicial)
                .fechaVenta(LocalDateTime.now())
                .congelada(congelarVenta)
                .observaciones("Compra Web Online - Acudiente: " + nombreClienteRespuesta)
                .build();

        Venta ventaGuardada = ventaRepository.save(venta);

        // 6. Persistir Detalles (con snapshot de menor para órdenes PENDIENTE sin asociación de entidad Menor)
        List<DetalleVenta> detallesGuardados = new ArrayList<>();
        for (ItemProcesado item : itemsProcesados) {
            BigDecimal subtotalDetalle = item.precioUnitario().multiply(BigDecimal.valueOf(item.cantidad())).setScale(2, RoundingMode.HALF_UP);

            DetalleVenta detalle = DetalleVenta.builder()
                    .venta(ventaGuardada)
                    .atraccion(item.atraccion())
                    .menor(item.menor())
                    .menorNombreSnapshot(item.menorNombre())
                    .menorEdadSnapshot(item.menorEdad())
                    .tipoTarifa(item.tipoTarifa())
                    .tarifaTiempoId(item.tarifaTiempoId())
                    .tarifaEventoId(item.tarifaEventoId())
                    .cantidad(item.cantidad())
                    .precioUnitario(item.precioUnitario())
                    .subtotal(subtotalDetalle)
                    .build();

            detallesGuardados.add(detalleVentaRepository.save(detalle));
        }

        if (!pagoSimuladoHabilitado) {
            return new CompraOnlineResponseDTO(
                    ventaGuardada.getId(),
                    codigoOrden,
                    cliente.getNumeroDocumento(),
                    nombreClienteRespuesta,
                    correoSolicitud,
                    baseGravable,
                    impuestos,
                    total,
                    request.metodoPago(),
                    ventaGuardada.getFechaVenta(),
                    List.of(),
                    EstadoVenta.PENDIENTE
            );
        }

        List<TicketOnlineDTO> ticketsEmitidos = emitirTicketsYNotificar(
                ventaGuardada,
                detallesGuardados,
                itemsProcesados,
                nombreClienteRespuesta,
                correoSolicitud,
                "EMISION_ONLINE: Orden #" + codigoOrden
        );

        return new CompraOnlineResponseDTO(
                ventaGuardada.getId(),
                codigoOrden,
                cliente.getNumeroDocumento(),
                nombreClienteRespuesta,
                correoSolicitud,
                baseGravable,
                impuestos,
                total,
                request.metodoPago(),
                ventaGuardada.getFechaVenta(),
                ticketsEmitidos,
                EstadoVenta.PAGADO
        );
    }

    @Override
    @Transactional
    public WebhookPagoTiendaResponseDTO confirmarPagoWebhook(String rawPayload, String signatureHeader, String timestampHeader) {
        validarVentanaTimestampWebhook(timestampHeader);
        validarFirmaWebhook(rawPayload, signatureHeader, timestampHeader);

        WebhookPagoTiendaRequestDTO dto;
        try {
            ObjectMapper mapper = objectMapper != null ? objectMapper : new ObjectMapper();
            dto = mapper.readValue(rawPayload, WebhookPagoTiendaRequestDTO.class);
        } catch (Exception ex) {
            throw new ReglaNegocioException("Payload de webhook de pago inválido.");
        }

        if (dto == null || dto.codigoOrden() == null || dto.codigoOrden().isBlank()
                || dto.estado() == null || dto.estado().isBlank()) {
            throw new ReglaNegocioException("El código de orden y estado de pago son obligatorios.");
        }
        if (dto.timestamp() != null) {
            validarEpochReplay(dto.timestamp());
        }

        String estadoUpper = dto.estado().trim().toUpperCase();
        if (!"APROBADO".equals(estadoUpper) && !"PAGADO".equals(estadoUpper)) {
            throw new ReglaNegocioException("El estado del pago webhook no es aprobado: " + dto.estado());
        }

        String codigoOrden = dto.codigoOrden().trim();
        Venta venta = ventaRepository.findByCodigoOrden(codigoOrden)
                .orElseThrow(() -> new RecursoNoEncontradoException("Orden no encontrada: " + codigoOrden));

        if (dto.monto() != null) {
            BigDecimal montoRecibido = dto.monto().setScale(2, RoundingMode.HALF_UP);
            BigDecimal montoOrden = venta.getMontoTotal() != null
                    ? venta.getMontoTotal().setScale(2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            if (montoRecibido.compareTo(montoOrden) != 0) {
                throw new ConflictoException("El monto reportado por la pasarela no coincide con el total de la orden.");
            }
        }

        int filas = ventaRepository.confirmarPagoPendiente(venta.getId());
        if (filas == 0) {
            Venta actual = ventaRepository.findByCodigoOrden(codigoOrden).orElse(venta);
            if (EstadoVenta.PAGADO.equals(actual.getEstadoVenta())) {
                List<Ticket> ticketsPrevios = ticketRepository.findByDetalleVentaVentaIdOrderByFechaEmisionAsc(actual.getId());
                int cantidad = ticketsPrevios != null ? ticketsPrevios.size() : 0;
                return new WebhookPagoTiendaResponseDTO(
                        actual.getCodigoOrden(),
                        EstadoVenta.PAGADO,
                        cantidad,
                        true,
                        actual.getMontoTotal()
                );
            }
            throw new ReglaNegocioException("La orden " + codigoOrden + " no puede confirmarse en estado " + actual.getEstadoVenta());
        }

        List<Ticket> existentes = ticketRepository.findByDetalleVentaVentaIdOrderByFechaEmisionAsc(venta.getId());
        if (existentes != null && !existentes.isEmpty()) {
            return new WebhookPagoTiendaResponseDTO(
                    venta.getCodigoOrden(),
                    EstadoVenta.PAGADO,
                    existentes.size(),
                    true,
                    venta.getMontoTotal()
            );
        }

        List<DetalleVenta> detalles = venta.getDetalles() != null && !venta.getDetalles().isEmpty()
                ? venta.getDetalles()
                : detalleVentaRepository.findByVentaId(venta.getId());

        TarifaMapBundle tarifas = cargarTarifasPorDetalles(detalles);
        Map<Long, Integer> duracionesPorTarifa = tarifas.duracionesPorTarifa();
        Map<Long, Integer> intentosPorTarifa = tarifas.intentosPorTarifa();

        List<ItemProcesado> itemsProcesados = new ArrayList<>();
        for (DetalleVenta dv : detalles) {
            int durBase = resolverTarifa().resolverDuracionBase(dv.getAtraccion());
            int durItem = durBase;
            if (dv.getTarifaTiempoId() != null) {
                if (duracionesPorTarifa.containsKey(dv.getTarifaTiempoId())) {
                    durItem = duracionesPorTarifa.get(dv.getTarifaTiempoId());
                } else if (tarifaTiempoRepository != null) {
                    Optional<TarifaTiempo> ttOpt = tarifaTiempoRepository.findById(dv.getTarifaTiempoId());
                    if (ttOpt.isPresent() && ttOpt.get().getDuracionMinutos() != null) {
                        durItem = ttOpt.get().getDuracionMinutos();
                        duracionesPorTarifa.put(dv.getTarifaTiempoId(), durItem);
                    }
                }
            }
            String modTexto = resolverTarifa().resolverModalidadTexto(
                    dv, dv.getAtraccion(), duracionesPorTarifa, intentosPorTarifa
            );
            String nombreMenor = resolverNombreMenorTicket(null, dv, "Invitado");
            Integer edadMenor = resolverEdadMenorTicket(null, dv);
            itemsProcesados.add(new ItemProcesado(
                    dv.getAtraccion(),
                    dv.getMenor(),
                    nombreMenor,
                    edadMenor,
                    dv.getTipoTarifa(),
                    dv.getTarifaTiempoId(),
                    dv.getTarifaEventoId(),
                    modTexto,
                    dv.getPrecioUnitario(),
                    dv.getCantidad() != null ? dv.getCantidad() : 1,
                    durItem
            ));
        }

        Cliente cliente = venta.getCliente();
        String nombreCliente = cliente != null ? cliente.getNombres() + " " + cliente.getApellidos() : "Cliente Online";
        String correo = cliente != null && cliente.getCorreo() != null ? cliente.getCorreo() : "";

        List<TicketOnlineDTO> ticketsEmitidos = emitirTicketsYNotificar(
                venta,
                detalles,
                itemsProcesados,
                nombreCliente,
                correo,
                "CONFIRMACION_WEBHOOK: Orden #" + codigoOrden
        );

        return new WebhookPagoTiendaResponseDTO(
                venta.getCodigoOrden(),
                EstadoVenta.PAGADO,
                ticketsEmitidos.size(),
                true,
                venta.getMontoTotal()
        );
    }

    private List<TicketOnlineDTO> emitirTicketsYNotificar(
            Venta venta,
            List<DetalleVenta> detalles,
            List<ItemProcesado> itemsProcesados,
            String nombreClienteCompleto,
            String correoDestino,
            String motivoAuditoria
    ) {
        Map<Long, List<Integer>> duracionesPorAtraccion = new LinkedHashMap<>();
        Map<Long, Atraccion> atraccionesPorId = new HashMap<>();
        for (ItemProcesado ip : itemsProcesados) {
            Long atrId = ip.atraccion().getId();
            atraccionesPorId.putIfAbsent(atrId, ip.atraccion());
            List<Integer> lista = duracionesPorAtraccion.computeIfAbsent(atrId, k -> new ArrayList<>());
            for (int c = 0; c < ip.cantidad(); c++) {
                lista.add(ip.duracionMinutos());
            }
        }
        Map<Long, Iterator<LocalDateTime>> horasPorAtraccion = new HashMap<>();
        LocalDateTime ahoraEstimacion = LocalDateTime.now();
        for (Map.Entry<Long, List<Integer>> entry : duracionesPorAtraccion.entrySet()) {
            Atraccion atr = atraccionesPorId.get(entry.getKey());
            List<Integer> duraciones = entry.getValue();
            List<LocalDateTime> horas = estimadorIngresoService != null
                    ? estimadorIngresoService.estimar(atr, duraciones, ahoraEstimacion)
                    : Collections.nCopies(duraciones.size(), (LocalDateTime) null);
            horasPorAtraccion.put(entry.getKey(), horas.iterator());
        }

        List<Ticket> ticketsPorGuardar = new ArrayList<>();
        List<AuditoriaTicket> auditoriasPorGuardar = new ArrayList<>();
        List<ItemProcesado> itemPorTicket = new ArrayList<>();
        List<String> ingresoTextoPorTicket = new ArrayList<>();
        List<LocalDateTime> horaEstimadaPorTicket = new ArrayList<>();

        for (int idx = 0; idx < itemsProcesados.size(); idx++) {
            ItemProcesado item = itemsProcesados.get(idx);
            DetalleVenta detalleGuardado = detalles.get(idx);
            Iterator<LocalDateTime> itHoras = horasPorAtraccion.get(item.atraccion().getId());

            List<UUID> uuids = uuidGeneratorService != null
                    ? uuidGeneratorService.generarUuidsUnicos(item.cantidad())
                    : generarUuidsFallback(item.cantidad());

            for (int i = 0; i < item.cantidad(); i++) {
                UUID uuidCodigo = uuids.get(i);
                LocalDateTime now = LocalDateTime.now();
                LocalDateTime horaEstimada = (itHoras != null && itHoras.hasNext()) ? itHoras.next() : null;
                String ingresoTexto = IngresoTextoFormatter.texto(horaEstimada, item.atraccion().getTipo());

                Ticket ticket = Ticket.builder()
                        .uuidCodigo(uuidCodigo)
                        .detalleVenta(detalleGuardado)
                        .menor(item.menor())
                        .estadoTicket(EstadoTicket.PAGADO)
                        .fechaEmision(now)
                        .horaIngresoEstimada(horaEstimada)
                        .build();
                ticketsPorGuardar.add(ticket);
                itemPorTicket.add(item);
                horaEstimadaPorTicket.add(horaEstimada);
                ingresoTextoPorTicket.add(ingresoTexto);

                auditoriasPorGuardar.add(AuditoriaTicket.builder()
                        .ticketUuid(uuidCodigo)
                        .estadoOrigen(null)
                        .estadoDestino("PAGADO")
                        .motivo(motivoAuditoria)
                        .fechaEvento(now)
                        .dispositivoInfo("PORTAL_WEB_PUBLICO")
                        .build());
            }
        }

        List<Ticket> ticketsGuardados = ticketRepository.saveAll(ticketsPorGuardar);
        auditoriaTicketRepository.saveAll(auditoriasPorGuardar);

        List<TicketOnlineDTO> ticketsEmitidos = new ArrayList<>(ticketsGuardados.size());
        for (int tIdx = 0; tIdx < ticketsGuardados.size(); tIdx++) {
            Ticket ticketGuardado = ticketsGuardados.get(tIdx);
            ItemProcesado item = itemPorTicket.get(tIdx);
            LocalDateTime horaEstimada = horaEstimadaPorTicket.get(tIdx);
            String ingresoTexto = ingresoTextoPorTicket.get(tIdx);
            ticketsEmitidos.add(new TicketOnlineDTO(
                    ticketGuardado.getUuidCodigo(),
                    item.atraccion().getId(),
                    item.atraccion().getNombre(),
                    item.menorNombre(),
                    item.menorEdad(),
                    item.tipoTarifa().name(),
                    item.modalidadTexto(),
                    item.precioUnitario(),
                    ticketGuardado.getEstadoTicket(),
                    ticketGuardado.getFechaEmision(),
                    ticketGuardado.getUuidCodigo().toString(),
                    horaEstimada,
                    ingresoTexto
            ));
        }

        final BigDecimal subtotalFinal = venta.getSubtotal();
        final BigDecimal impuestosFinal = venta.getImpuestos();
        final BigDecimal totalFinal = venta.getMontoTotal();
        final MetodoPago metodoPagoFinal = venta.getMetodoPago();
        final String codigoOrden = venta.getCodigoOrden();
        final List<TicketOnlineDTO> ticketsFinal = List.copyOf(ticketsEmitidos);

        ejecutarDespuesDeCommit(() -> {
            if (atraccionService != null) {
                atraccionService.invalidarCacheCatalogo();
            }
            if (tiendaCatalogoService != null) {
                tiendaCatalogoService.invalidarCache();
            }
            if (correoDestino != null && !correoDestino.isBlank()) {
                emailService.enviarBoletasCompraOnline(
                        correoDestino,
                        nombreClienteCompleto,
                        codigoOrden,
                        subtotalFinal,
                        impuestosFinal,
                        totalFinal,
                        metodoPagoFinal,
                        ticketsFinal
                );
            }
        });

        return ticketsEmitidos;
    }

    private CompraOnlineResponseDTO construirRespuestaDesdeVentaExistente(Venta venta, List<Ticket> ticketsPreCargados) {
        List<Ticket> tickets = ticketsPreCargados != null
                ? ticketsPreCargados
                : ticketRepository.findByDetalleVentaVentaIdOrderByFechaEmisionAsc(venta.getId());
        List<DetalleVenta> detallesParaTarifas = new ArrayList<>();
        if (tickets != null) {
            for (Ticket t : tickets) {
                if (t.getDetalleVenta() != null) {
                    detallesParaTarifas.add(t.getDetalleVenta());
                }
            }
        }
        TarifaMapBundle tarifas = cargarTarifasPorDetalles(detallesParaTarifas);

        List<TicketOnlineDTO> ticketDTOs = tickets == null ? List.of() : tickets.stream()
                .map(t -> {
                    DetalleVenta dv = t.getDetalleVenta();
                    Atraccion a = dv != null ? dv.getAtraccion() : null;
                    Menor m = t.getMenor();
                    String tipoTarifaStr = dv != null && dv.getTipoTarifa() != null ? dv.getTipoTarifa().name() : "TIEMPO";
                    String modTexto = resolverTarifa().resolverModalidadTexto(
                            dv, a, tarifas.duracionesPorTarifa(), tarifas.intentosPorTarifa()
                    );
                    return new TicketOnlineDTO(
                            t.getUuidCodigo(),
                            a != null ? a.getId() : null,
                            a != null ? a.getNombre() : "Atracción",
                            resolverNombreMenorTicket(m, dv, "Invitado"),
                            resolverEdadMenorTicket(m, dv),
                            tipoTarifaStr,
                            modTexto,
                            dv != null ? dv.getPrecioUnitario() : BigDecimal.ZERO,
                            t.getEstadoTicket(),
                            t.getFechaEmision(),
                            t.getUuidCodigo().toString(),
                            t.getHoraIngresoEstimada(),
                            IngresoTextoFormatter.texto(t.getHoraIngresoEstimada(), a != null ? a.getTipo() : null)
                    );
                })
                .toList();

        Cliente cliente = venta.getCliente();
        String nombreCliente = cliente != null ? cliente.getNombres() + " " + cliente.getApellidos() : "Cliente Online";
        return new CompraOnlineResponseDTO(
                venta.getId(),
                venta.getCodigoOrden(),
                cliente != null ? cliente.getNumeroDocumento() : "",
                nombreCliente,
                cliente != null ? cliente.getCorreo() : "",
                venta.getSubtotal(),
                venta.getImpuestos(),
                venta.getMontoTotal(),
                venta.getMetodoPago(),
                venta.getFechaVenta(),
                ticketDTOs,
                venta.getEstadoVenta()
        );
    }

    private List<UUID> generarUuidsFallback(int cantidad) {
        List<UUID> uuids = new ArrayList<>(cantidad);
        for (int i = 0; i < cantidad; i++) {
            uuids.add(UUID.randomUUID());
        }
        return uuids;
    }

    private String generarCodigoOrdenUnico() {
        return resolverWebhookHelper().generarCodigoOrdenUnico(ventaRepository::existsByCodigoOrden);
    }

    private void validarVentanaTimestampWebhook(String timestampHeader) {
        if (timestampHeader == null || timestampHeader.isBlank()) {
            return;
        }
        try {
            long parsed = Long.parseLong(timestampHeader.trim());
            validarEpochReplay(parsed);
        } catch (NumberFormatException ex) {
            throw new AccessDeniedException("Cabecera X-Webhook-Timestamp inválida.");
        }
    }

    private void validarEpochReplay(long epochValor) {
        long epochSegundos = epochValor > 1_000_000_000_000L ? epochValor / 1000L : epochValor;
        long diff = Math.abs(Instant.now().getEpochSecond() - epochSegundos);
        if (diff > WEBHOOK_MAX_DRIFT_SECONDS) {
            throw new AccessDeniedException("Webhook expirado o fuera de la ventana anti-replay permitida.");
        }
    }

    private void validarFirmaWebhook(String rawPayload, String signatureHeader, String timestampHeader) {
        try {
            resolverWebhookHelper().validarFirmaWebhook(rawPayload, signatureHeader, webhookSecret);
        } catch (AccessDeniedException ex) {
            if (timestampHeader != null && !timestampHeader.isBlank() && rawPayload != null) {
                resolverWebhookHelper().validarFirmaWebhook(timestampHeader.trim() + "." + rawPayload, signatureHeader, webhookSecret);
                return;
            }
            throw ex;
        }
    }

    private String resolverNombreMenorTicket(Menor menor, DetalleVenta dv, String fallback) {
        if (menor != null && menor.getNombreCompleto() != null && !menor.getNombreCompleto().isBlank()) {
            return menor.getNombreCompleto();
        }
        if (dv != null && dv.getMenorNombreSnapshot() != null && !dv.getMenorNombreSnapshot().isBlank()) {
            return dv.getMenorNombreSnapshot();
        }
        if (dv != null && dv.getMenor() != null && dv.getMenor().getNombreCompleto() != null) {
            return dv.getMenor().getNombreCompleto();
        }
        return fallback;
    }

    private Integer resolverEdadMenorTicket(Menor menor, DetalleVenta dv) {
        if (menor != null && menor.getEdad() != null) {
            return menor.getEdad();
        }
        if (dv != null && dv.getMenorEdadSnapshot() != null) {
            return dv.getMenorEdadSnapshot();
        }
        return (dv != null && dv.getMenor() != null) ? dv.getMenor().getEdad() : null;
    }

    private TarifaMapBundle cargarTarifasPorDetalles(Collection<DetalleVenta> detalles) {
        Map<Long, Integer> duracionesPorTarifa = new HashMap<>();
        Map<Long, Integer> intentosPorTarifa = new HashMap<>();
        if (detalles == null || detalles.isEmpty()) {
            return new TarifaMapBundle(duracionesPorTarifa, intentosPorTarifa);
        }
        Set<Long> tarifaTiempoIds = new HashSet<>();
        Set<Long> tarifaEventoIds = new HashSet<>();
        for (DetalleVenta dv : detalles) {
            if (dv != null) {
                if (dv.getTarifaTiempoId() != null) {
                    tarifaTiempoIds.add(dv.getTarifaTiempoId());
                }
                if (dv.getTarifaEventoId() != null) {
                    tarifaEventoIds.add(dv.getTarifaEventoId());
                }
            }
        }
        if (!tarifaTiempoIds.isEmpty() && tarifaTiempoRepository != null) {
            List<TarifaTiempo> encontradas = tarifaTiempoRepository.findAllById(tarifaTiempoIds);
            if (encontradas != null) {
                for (TarifaTiempo tt : encontradas) {
                    if (tt != null && tt.getId() != null && tt.getDuracionMinutos() != null) {
                        duracionesPorTarifa.put(tt.getId(), tt.getDuracionMinutos());
                    }
                }
            }
        }
        if (!tarifaEventoIds.isEmpty() && tarifaEventoRepository != null) {
            List<TarifaEvento> encontradas = tarifaEventoRepository.findAllById(tarifaEventoIds);
            if (encontradas != null) {
                for (TarifaEvento te : encontradas) {
                    if (te != null && te.getId() != null && te.getIntentos() != null) {
                        intentosPorTarifa.put(te.getId(), te.getIntentos());
                    }
                }
            }
        }
        return new TarifaMapBundle(duracionesPorTarifa, intentosPorTarifa);
    }

    private record TarifaMapBundle(Map<Long, Integer> duracionesPorTarifa, Map<Long, Integer> intentosPorTarifa) {}

    private record ItemProcesado(
            Atraccion atraccion,
            Menor menor,
            String menorNombre,
            Integer menorEdad,
            TipoTarifa tipoTarifa,
            Long tarifaTiempoId,
            Long tarifaEventoId,
            String modalidadTexto,
            BigDecimal precioUnitario,
            int cantidad,
            int duracionMinutos
    ) {}

    @Override
    @Transactional(readOnly = true)
    public List<TicketOnlineDTO> consultarBoletosActivos(String documento, String correo, String codigoOrden) {
        if (documento == null || documento.isBlank()) {
            throw new ReglaNegocioException("El número de documento es obligatorio para consultar boletos.");
        }

        String docLimpio = documento.trim();
        String correoLimpio = (correo != null && !correo.isBlank()) ? correo.trim().toLowerCase() : null;
        String ordenLimpia = (codigoOrden != null && !codigoOrden.isBlank()) ? codigoOrden.trim().toUpperCase() : null;

        if (correoLimpio == null && ordenLimpia == null) {
            throw new ReglaNegocioException("Debe ingresar el correo electrónico o el código de orden para consultar sus boletos.");
        }

        LocalDateTime desdeHoy = LocalDate.now().atStartOfDay();

        List<Ticket> tickets = (ordenLimpia != null)
                ? ticketRepository.buscarBoletosActivosPorDocumentoYOrden(docLimpio, ordenLimpia, ESTADOS_TICKET_ACTIVOS, desdeHoy)
                : ticketRepository.buscarBoletosActivosPorDocumentoYCorreo(docLimpio, correoLimpio, ESTADOS_TICKET_ACTIVOS, desdeHoy);

        if (tickets == null || tickets.isEmpty()) {
            return List.of();
        }

        List<DetalleVenta> detallesTickets = tickets.stream()
                .map(Ticket::getDetalleVenta)
                .filter(Objects::nonNull)
                .toList();
        TarifaMapBundle tarifas = cargarTarifasPorDetalles(detallesTickets);
        Map<Long, Integer> duracionesPorTarifa = tarifas.duracionesPorTarifa();
        Map<Long, Integer> intentosPorTarifa = tarifas.intentosPorTarifa();

        return tickets.stream()
                .map(t -> {
                    DetalleVenta dv = t.getDetalleVenta();
                    Atraccion a = dv != null ? dv.getAtraccion() : null;
                    Menor m = t.getMenor();
                    TipoTarifa tipoTarifa = dv != null ? dv.getTipoTarifa() : null;
                    String tipoTarifaStr = tipoTarifa != null ? tipoTarifa.name() : "ESTANDAR";
                    String modTexto = resolverModalidadTexto(dv, a, duracionesPorTarifa, intentosPorTarifa);
                    LocalDateTime horaEstimada = t.getHoraIngresoEstimada();
                    String ingresoTexto = IngresoTextoFormatter.texto(horaEstimada, a != null ? a.getTipo() : null);

                    return new TicketOnlineDTO(
                            t.getUuidCodigo(),
                            a != null ? a.getId() : null,
                            a != null ? a.getNombre() : "Atracción",
                            resolverNombreMenorTicket(m, dv, "General"),
                            resolverEdadMenorTicket(m, dv),
                            tipoTarifaStr,
                            modTexto,
                            dv != null ? dv.getPrecioUnitario() : BigDecimal.ZERO,
                            t.getEstadoTicket(),
                            t.getFechaEmision(),
                            t.getUuidCodigo().toString(),
                            horaEstimada,
                            ingresoTexto
                    );
                })
                .toList();
    }

    private String resolverModalidadTexto(
            DetalleVenta dv,
            Atraccion atr,
            Map<Long, Integer> duracionesPorTarifa,
            Map<Long, Integer> intentosPorTarifa
    ) {
        return resolverTarifa().resolverModalidadTexto(dv, atr, duracionesPorTarifa, intentosPorTarifa);
    }

    private void ejecutarDespuesDeCommit(Runnable accion) {
        com.software.territoriodeninos.util.TransaccionUtil.ejecutarDespuesDeCommit(accion);
    }
}
