package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ConfiguracionParqueDTO;
import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.entity.PaqueteAlquiler;
import com.software.territoriodeninos.entity.ReservaAlquiler;
import com.software.territoriodeninos.entity.ReservaAlquilerItem;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.RecursoNoEncontradoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.PaqueteAlquilerRepository;
import com.software.territoriodeninos.repository.ReservaAlquilerRepository;
import com.software.territoriodeninos.util.*;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlquilerServiceImpl implements AlquilerService {

    private static final DateTimeFormatter FECHA_CODIGO_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    private final PaqueteAlquilerRepository paqueteRepository;
    private final ReservaAlquilerRepository reservaRepository;
    private final ConfiguracionParqueService configuracionParqueService;
    private final EmailService emailService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TiendaWebhookHelper tiendaWebhookHelper;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    private final TiendaWebhookHelper webhookHelperFallback = new TiendaWebhookHelper();

    @Setter
    @Value("${app.tienda.pago-simulado-habilitado:false}")
    private boolean pagoSimuladoHabilitado = true;

    private TiendaWebhookHelper resolverWebhookHelper() {
        return tiendaWebhookHelper != null ? tiendaWebhookHelper : webhookHelperFallback;
    }

    @Override
    @Transactional(readOnly = true)
    public TiendaConfigPublicaDTO obtenerConfiguracionPublica() {
        ConfiguracionParqueDTO cfg = configuracionParqueService.obtenerConfiguracion();
        return new TiendaConfigPublicaDTO(
                cfg.getNombreComercial(),
                cfg.getEslogan(),
                cfg.getDireccion(),
                cfg.getCiudad(),
                cfg.getTelefono(),
                cfg.getHorarioAtencion(),
                cfg.getInstagramHandle(),
                cfg.getFacebookHandle(),
                cfg.getGoogleMapsUrl(),
                Boolean.TRUE.equals(cfg.getPromoMiercolesActiva()),
                cfg.getPromoMiercolesTitulo(),
                cfg.getPromoMiercolesDetalle(),
                cfg.getPorcentajeAnticipoAlquiler() != null ? cfg.getPorcentajeAnticipoAlquiler() : 50,
                cfg.getPoliticasSeguridad()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaqueteAlquilerDTO> obtenerCatalogoPublico() {
        return paqueteRepository.findByActivoTrueOrderByOrdenVisualAscIdAsc().stream()
                .map(PaqueteAlquilerDTO::fromEntity)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request) {
        return crearReservaPublica(request, null);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request, String idempotencyKey) {
        if (request.website() != null && !request.website().isBlank()) {
            throw new ReglaNegocioException("Solicitud inválida.");
        }
        if (request.fechaEvento().isBefore(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha del evento no puede ser anterior a hoy.");
        }

        String idempotencyLimpia = IdempotencyUtil.validarYNormalizarClave(idempotencyKey);
        String fingerprint = idempotencyLimpia != null ? calcularFingerprintReserva(request) : null;

        if (idempotencyLimpia != null) {
            Optional<ReservaAlquilerResponseDTO> existente = buscarReservaIdempotenteSiValida(idempotencyLimpia, fingerprint);
            if (existente.isPresent()) {
                return existente.get();
            }
        }

        if (transactionManager == null) {
            return ejecutarCrearReservaTx(request, idempotencyLimpia, fingerprint);
        }

        try {
            TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
            return writeTx.execute(status -> ejecutarCrearReservaTx(request, idempotencyLimpia, fingerprint));
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyLimpia != null) {
                TransactionTemplate readTx = new TransactionTemplate(transactionManager);
                readTx.setReadOnly(true);
                Optional<ReservaAlquilerResponseDTO> recuperada = readTx.execute(
                        status -> buscarReservaIdempotenteSiValida(idempotencyLimpia, fingerprint)
                );
                if (recuperada != null && recuperada.isPresent()) {
                    return recuperada.get();
                }
            }
            throw ex;
        }
    }

    private Optional<ReservaAlquilerResponseDTO> buscarReservaIdempotenteSiValida(String idempotencyLimpia, String fingerprint) {
        Optional<ReservaAlquiler> existente = reservaRepository.findByIdempotencyKey(idempotencyLimpia);
        if (existente.isEmpty()) {
            return Optional.empty();
        }
        ReservaAlquiler reserva = existente.get();
        if (!IdempotencyUtil.coincideFingerprint(reserva.getIdempotencyFingerprint(), fingerprint)) {
            throw new ConflictoException("La cabecera Idempotency-Key ya fue utilizada para otra solicitud.");
        }
        return Optional.of(ReservaAlquilerResponseDTO.fromEntityPublico(reserva));
    }

    private String calcularFingerprintReserva(ReservaAlquilerRequestDTO request) {
        String itemsCanonicos = request.items().stream()
                .map(i -> i.paqueteId() + ":" + i.cantidad())
                .sorted()
                .collect(java.util.stream.Collectors.joining(";"));
        return IdempotencyUtil.calcularFingerprint(
                request.documentoCliente() != null ? request.documentoCliente().trim() : "",
                request.correoCliente() != null ? request.correoCliente().trim().toLowerCase(Locale.ROOT) : "",
                String.valueOf(request.fechaEvento()),
                request.modalidadPago() != null ? request.modalidadPago().name() : "",
                itemsCanonicos
        );
    }

    protected ReservaAlquilerResponseDTO ejecutarCrearReservaTx(
            ReservaAlquilerRequestDTO request,
            String idempotencyLimpia,
            String fingerprint
    ) {

        List<Long> paqueteIds = request.items().stream()
                .map(ItemReservaAlquilerRequestDTO::paqueteId)
                .distinct()
                .toList();
        Map<Long, PaqueteAlquiler> paquetesPorId = new HashMap<>();
        for (PaqueteAlquiler p : paqueteRepository.findAllById(paqueteIds)) {
            paquetesPorId.put(p.getId(), p);
        }

        int horasAdicionales = request.horasAdicionales() != null ? request.horasAdicionales() : 0;
        BigDecimal totalEstimado = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean requiereCotizacionItems = horasAdicionales > 0;
        List<ReservaAlquilerItem> itemsEntidad = new ArrayList<>();

        for (ItemReservaAlquilerRequestDTO itemReq : request.items()) {
            PaqueteAlquiler paquete = paquetesPorId.get(itemReq.paqueteId());
            if (paquete == null || !Boolean.TRUE.equals(paquete.getActivo())) {
                throw new ReglaNegocioException("El paquete seleccionado no está disponible: " + itemReq.paqueteId());
            }

            boolean esBajoCotizacion = Boolean.TRUE.equals(paquete.getBajoCotizacion()) || paquete.getPrecio() == null;
            BigDecimal precioUnitario = esBajoCotizacion ? null : paquete.getPrecio().setScale(2, RoundingMode.HALF_UP);
            BigDecimal subtotal = esBajoCotizacion
                    ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                    : precioUnitario.multiply(BigDecimal.valueOf(itemReq.cantidad())).setScale(2, RoundingMode.HALF_UP);

            if (esBajoCotizacion) {
                requiereCotizacionItems = true;
            } else {
                totalEstimado = totalEstimado.add(subtotal);
            }

            itemsEntidad.add(ReservaAlquilerItem.builder()
                    .paquete(paquete)
                    .nombrePaquete(paquete.getNombre())
                    .cantidad(itemReq.cantidad())
                    .precioUnitario(precioUnitario)
                    .subtotal(subtotal)
                    .bajoCotizacion(esBajoCotizacion)
                    .build());
        }

        String municipioLimpio = request.municipio().trim();
        boolean requiereCotizacionTransporte = !normalizarSinTildes(municipioLimpio).equals("armenia");

        ConfiguracionParqueDTO cfg = configuracionParqueService.obtenerConfiguracion();
        int porcentajeAnticipo = cfg.getPorcentajeAnticipoAlquiler() != null ? cfg.getPorcentajeAnticipoAlquiler() : 50;

        ModalidadPagoAlquiler modalidadFinal = request.modalidadPago();
        MetodoPago metodoPagoFinal = null;
        String referenciaPagoFinal = null;
        BigDecimal montoPagado = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (totalEstimado.compareTo(BigDecimal.ZERO) == 0 || modalidadFinal == ModalidadPagoAlquiler.POR_COTIZAR) {
            modalidadFinal = ModalidadPagoAlquiler.POR_COTIZAR;
        } else {
            metodoPagoFinal = validarMetodoPagoOnline(request.metodoPago());
            if (pagoSimuladoHabilitado) {
                if (request.codigoReferenciaPago() == null || request.codigoReferenciaPago().isBlank()) {
                    throw new ReglaNegocioException("El código de referencia de pago es obligatorio para pagos en línea.");
                }
                referenciaPagoFinal = request.codigoReferenciaPago().trim();

                if (modalidadFinal == ModalidadPagoAlquiler.TOTAL) {
                    montoPagado = totalEstimado;
                } else {
                    montoPagado = totalEstimado
                            .multiply(BigDecimal.valueOf(porcentajeAnticipo))
                            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                            .setScale(2, RoundingMode.HALF_UP);
                }
            } else {
                // Con pasarela real aún no confirmada vía webhook, la reserva queda pendiente sin saldo acreditado
                referenciaPagoFinal = normalizarTextoOpcional(request.codigoReferenciaPago());
            }
        }

        BigDecimal saldoPendiente = totalEstimado.subtract(montoPagado).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        ReservaAlquiler reserva = ReservaAlquiler.builder()
                .codigoReserva(generarCodigoReservaUnico())
                .idempotencyKey(idempotencyLimpia)
                .idempotencyFingerprint(fingerprint)
                .nombreCliente(request.nombreCliente().trim())
                .documentoCliente(request.documentoCliente().trim())
                .telefonoCliente(request.telefonoCliente().trim())
                .correoCliente(request.correoCliente().trim().toLowerCase(Locale.ROOT))
                .fechaEvento(request.fechaEvento())
                .horaInicio(request.horaInicio().trim())
                .horasAdicionales(horasAdicionales)
                .municipio(municipioLimpio)
                .direccionEvento(request.direccionEvento().trim())
                .observaciones(request.observaciones() != null ? request.observaciones().trim() : null)
                .modalidadPago(modalidadFinal)
                .metodoPago(metodoPagoFinal)
                .codigoReferenciaPago(referenciaPagoFinal)
                .porcentajeAnticipo(porcentajeAnticipo)
                .totalEstimado(totalEstimado)
                .montoPagado(montoPagado)
                .saldoPendiente(saldoPendiente)
                .requiereCotizacionTransporte(requiereCotizacionTransporte)
                .requiereCotizacionItems(requiereCotizacionItems)
                .estado(EstadoReservaAlquiler.PENDIENTE)
                .build();

        for (ReservaAlquilerItem item : itemsEntidad) {
            reserva.addItem(item);
        }

        ReservaAlquiler guardada = reservaRepository.save(reserva);
        ReservaAlquilerResponseDTO response = ReservaAlquilerResponseDTO.fromEntityPublico(guardada);
        TransaccionUtil.ejecutarDespuesDeCommit(() -> emailService.enviarConfirmacionReservaAlquiler(response));
        log.info("Reserva de alquiler creada: {} (modalidad={}, pagado={})", guardada.getCodigoReserva(), modalidadFinal, montoPagado);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public ReservaAlquilerResponseDTO consultarReservaPublica(String codigoReserva, String documento) {
        if (codigoReserva == null || codigoReserva.isBlank() || documento == null || documento.isBlank()) {
            throw new ReglaNegocioException("El código de reserva y el número de documento son obligatorios.");
        }
        ReservaAlquiler reserva = reservaRepository
                .findByCodigoReservaIgnoreCaseAndDocumentoCliente(codigoReserva.trim(), documento.trim())
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "No se encontró una reserva con el código y documento proporcionados."
                ));
        return ReservaAlquilerResponseDTO.fromEntityPublico(reserva);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaqueteAlquilerDTO> listarTodosPaquetes() {
        return paqueteRepository.findAllByOrderByOrdenVisualAscIdAsc().stream()
                .map(PaqueteAlquilerDTO::fromEntity)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaqueteAlquilerDTO> listarTodosPaquetesPaginado(Pageable pageable) {
        return paqueteRepository.findAllByOrderByOrdenVisualAscIdAsc(pageable)
                .map(PaqueteAlquilerDTO::fromEntity);
    }

    @Override
    @Transactional
    public PaqueteAlquilerDTO crearPaquete(PaqueteAlquilerRequestDTO request) {
        String codigo = resolverCodigoUnico(request.codigo(), request.nombre());
        if (paqueteRepository.existsByCodigoIgnoreCase(codigo)) {
            throw new ConflictoException("Ya existe un paquete de alquiler con el código: " + codigo);
        }

        boolean bajoCotizacion = Boolean.TRUE.equals(request.bajoCotizacion());
        validarPrecioPaquete(bajoCotizacion, request.precio());
        String imagenUrlValida = ImagenUrlValidator.normalizarYValidar(request.imagenUrl());

        PaqueteAlquiler entidad = PaqueteAlquiler.builder()
                .codigo(codigo)
                .nombre(request.nombre().trim())
                .categoria(request.categoria())
                .descripcion(request.descripcion() != null ? request.descripcion().trim() : null)
                .imagenUrl(imagenUrlValida)
                .precio(bajoCotizacion ? null : request.precio().setScale(2, RoundingMode.HALF_UP))
                .bajoCotizacion(bajoCotizacion)
                .horasIncluidas(request.horasIncluidas() != null ? request.horasIncluidas() : 4)
                .operariosIncluidos(request.operariosIncluidos() != null ? request.operariosIncluidos() : 1)
                .incluyeTransporteArmenia(request.incluyeTransporteArmenia() != null ? request.incluyeTransporteArmenia() : true)
                .destacado(Boolean.TRUE.equals(request.destacado()))
                .etiquetaEspecial(normalizarTextoOpcional(request.etiquetaEspecial()))
                .ordenVisual(request.ordenVisual() != null ? request.ordenVisual() : 0)
                .activo(request.activo() != null ? request.activo() : true)
                .build();

        return PaqueteAlquilerDTO.fromEntity(paqueteRepository.save(entidad));
    }

    @Override
    @Transactional
    public PaqueteAlquilerDTO actualizarPaquete(Long id, PaqueteAlquilerRequestDTO request) {
        PaqueteAlquiler entidad = paqueteRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Paquete de alquiler no encontrado con ID: " + id));

        boolean bajoCotizacion = Boolean.TRUE.equals(request.bajoCotizacion());
        validarPrecioPaquete(bajoCotizacion, request.precio());
        String imagenUrlValida = ImagenUrlValidator.normalizarYValidar(request.imagenUrl());

        if (request.codigo() != null && !request.codigo().isBlank()) {
            String nuevoCodigo = normalizarCodigo(request.codigo());
            if (!nuevoCodigo.equalsIgnoreCase(entidad.getCodigo()) && paqueteRepository.existsByCodigoIgnoreCase(nuevoCodigo)) {
                throw new ConflictoException("Ya existe otro paquete con el código: " + nuevoCodigo);
            }
            entidad.setCodigo(nuevoCodigo);
        }

        entidad.setNombre(request.nombre().trim());
        entidad.setCategoria(request.categoria());
        entidad.setDescripcion(request.descripcion() != null ? request.descripcion().trim() : null);
        entidad.setImagenUrl(imagenUrlValida);
        entidad.setBajoCotizacion(bajoCotizacion);
        entidad.setPrecio(bajoCotizacion ? null : request.precio().setScale(2, RoundingMode.HALF_UP));
        if (request.horasIncluidas() != null) entidad.setHorasIncluidas(request.horasIncluidas());
        if (request.operariosIncluidos() != null) entidad.setOperariosIncluidos(request.operariosIncluidos());
        if (request.incluyeTransporteArmenia() != null) entidad.setIncluyeTransporteArmenia(request.incluyeTransporteArmenia());
        if (request.destacado() != null) entidad.setDestacado(request.destacado());
        entidad.setEtiquetaEspecial(normalizarTextoOpcional(request.etiquetaEspecial()));
        if (request.ordenVisual() != null) entidad.setOrdenVisual(request.ordenVisual());
        if (request.activo() != null) entidad.setActivo(request.activo());

        return PaqueteAlquilerDTO.fromEntity(paqueteRepository.save(entidad));
    }

    @Override
    @Transactional
    public PaqueteAlquilerDTO cambiarEstadoPaquete(Long id, boolean activo) {
        PaqueteAlquiler entidad = paqueteRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Paquete de alquiler no encontrado con ID: " + id));
        entidad.setActivo(activo);
        return PaqueteAlquilerDTO.fromEntity(paqueteRepository.save(entidad));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservaAlquilerResponseDTO> listarReservas(EstadoReservaAlquiler estado) {
        List<ReservaAlquiler> lista = estado != null
                ? reservaRepository.findByEstadoOrderByFechaCreacionDesc(estado)
                : reservaRepository.findAllByOrderByFechaCreacionDesc();
        return lista.stream().map(ReservaAlquilerResponseDTO::fromEntity).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ReservaAlquilerResponseDTO> listarReservasPaginado(EstadoReservaAlquiler estado, Pageable pageable) {
        Page<ReservaAlquiler> pagina = estado != null
                ? reservaRepository.findByEstadoOrderByFechaCreacionDesc(estado, pageable)
                : reservaRepository.findAllByOrderByFechaCreacionDesc(pageable);
        return pagina.map(ReservaAlquilerResponseDTO::fromEntity);
    }

    @Override
    @Transactional
    public ReservaAlquilerResponseDTO actualizarReservaAdmin(Long id, ReservaAlquilerAdminUpdateDTO request) {
        ReservaAlquiler reserva = reservaRepository.findWithItemsById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva de alquiler no encontrada con ID: " + id));

        if (reserva.getEstado() == EstadoReservaAlquiler.CANCELADA
                || reserva.getEstado() == EstadoReservaAlquiler.FINALIZADA) {
            throw new ConflictoException(
                    "No se puede modificar una reserva en estado terminal (" + reserva.getEstado() + ")."
            );
        }

        if (request.estado() != null) {
            validarTransicionEstadoReserva(reserva.getEstado(), request.estado());
            reserva.setEstado(request.estado());
        }
        if (request.totalEstimado() != null) {
            reserva.setTotalEstimado(request.totalEstimado().setScale(2, RoundingMode.HALF_UP));
        }
        if (request.montoPagado() != null) {
            reserva.setMontoPagado(request.montoPagado().setScale(2, RoundingMode.HALF_UP));
        }
        if (reserva.getMontoPagado().compareTo(reserva.getTotalEstimado()) > 0) {
            throw new ReglaNegocioException("El monto pagado no puede superar el total estimado.");
        }
        reserva.setSaldoPendiente(
                reserva.getTotalEstimado().subtract(reserva.getMontoPagado()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
        );
        if (request.notasAdmin() != null) {
            reserva.setNotasAdmin(request.notasAdmin().trim());
        }

        return ReservaAlquilerResponseDTO.fromEntity(reservaRepository.save(reserva));
    }

    private void validarTransicionEstadoReserva(EstadoReservaAlquiler actual, EstadoReservaAlquiler nuevo) {
        if (actual == null || nuevo == null || actual == nuevo) {
            return;
        }
        boolean permitida = switch (actual) {
            case PENDIENTE -> nuevo == EstadoReservaAlquiler.CONFIRMADA
                    || nuevo == EstadoReservaAlquiler.EN_EJECUCION
                    || nuevo == EstadoReservaAlquiler.CANCELADA;
            case CONFIRMADA -> nuevo == EstadoReservaAlquiler.EN_EJECUCION
                    || nuevo == EstadoReservaAlquiler.FINALIZADA
                    || nuevo == EstadoReservaAlquiler.CANCELADA;
            case EN_EJECUCION -> nuevo == EstadoReservaAlquiler.FINALIZADA
                    || nuevo == EstadoReservaAlquiler.CANCELADA;
            case FINALIZADA, CANCELADA -> false;
        };
        if (!permitida) {
            throw new ConflictoException(
                    "Transición de estado de reserva no permitida: " + actual + " -> " + nuevo + "."
            );
        }
    }

    private void validarPrecioPaquete(boolean bajoCotizacion, BigDecimal precio) {
        if (!bajoCotizacion && (precio == null || precio.compareTo(BigDecimal.ZERO) <= 0)) {
            throw new ReglaNegocioException("Debe especificar un precio mayor a 0 o marcar el paquete como Bajo Cotización.");
        }
    }

    private MetodoPago validarMetodoPagoOnline(String rawMetodo) {
        if (rawMetodo == null || rawMetodo.isBlank()) {
            throw new ReglaNegocioException("El método de pago en línea es obligatorio.");
        }
        try {
            MetodoPago metodo = MetodoPago.fromString(rawMetodo);
            if (!MetodoPago.esHabilitadoOnline(metodo)) {
                throw new ReglaNegocioException("Método de pago no habilitado para reservas en línea: " + rawMetodo);
            }
            return metodo;
        } catch (IllegalArgumentException ex) {
            throw new ReglaNegocioException("Método de pago inválido: " + rawMetodo);
        }
    }

    private String generarCodigoReservaUnico() {
        String prefijo = "ALQ-" + LocalDate.now().format(FECHA_CODIGO_FMT) + "-";
        return resolverWebhookHelper().generarCodigoConPrefijoUnico(
                prefijo,
                10,
                reservaRepository::existsByCodigoReserva
        );
    }

    private String resolverCodigoUnico(String codigo, String nombre) {
        String base = (codigo != null && !codigo.isBlank()) ? codigo : nombre;
        return normalizarCodigo(base);
    }

    private String normalizarCodigo(String raw) {
        String limpio = normalizarSinTildes(raw)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (limpio.isEmpty()) {
            limpio = "paquete-" + System.currentTimeMillis();
        }
        return limpio.length() > 60 ? limpio.substring(0, 60) : limpio;
    }

    private String normalizarSinTildes(String valor) {
        if (valor == null) return "";
        return Normalizer.normalize(valor.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private String normalizarTextoOpcional(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }
}
