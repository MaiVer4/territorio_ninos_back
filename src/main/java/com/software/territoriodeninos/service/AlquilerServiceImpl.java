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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlquilerServiceImpl implements AlquilerService {

    private static final Set<MetodoPago> METODOS_PAGO_ONLINE = EnumSet.of(
            MetodoPago.NEQUI,
            MetodoPago.PSE,
            MetodoPago.TARJETA,
            MetodoPago.TARJETA_DEBITO,
            MetodoPago.TARJETA_CREDITO,
            MetodoPago.DAVIPLATA,
            MetodoPago.TRANSFERENCIA
    );
    private static final DateTimeFormatter FECHA_CODIGO_FMT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String ALFABETO_CODIGO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final PaqueteAlquilerRepository paqueteRepository;
    private final ReservaAlquilerRepository reservaRepository;
    private final ConfiguracionParqueService configuracionParqueService;
    private final EmailService emailService;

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
    @Transactional
    public ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request) {
        if (request.website() != null && !request.website().isBlank()) {
            throw new ReglaNegocioException("Solicitud inválida.");
        }
        if (request.fechaEvento().isBefore(LocalDate.now())) {
            throw new ReglaNegocioException("La fecha del evento no puede ser anterior a hoy.");
        }

        List<Long> paqueteIds = request.items().stream()
                .map(ItemReservaAlquilerRequestDTO::paqueteId)
                .distinct()
                .toList();
        Map<Long, PaqueteAlquiler> paquetesPorId = new HashMap<>();
        for (PaqueteAlquiler p : paqueteRepository.findAllById(paqueteIds)) {
            paquetesPorId.put(p.getId(), p);
        }

        BigDecimal totalEstimado = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean requiereCotizacionItems = false;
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
        }

        BigDecimal saldoPendiente = totalEstimado.subtract(montoPagado).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        ReservaAlquiler reserva = ReservaAlquiler.builder()
                .codigoReserva(generarCodigoReservaUnico())
                .nombreCliente(request.nombreCliente().trim())
                .documentoCliente(request.documentoCliente().trim())
                .telefonoCliente(request.telefonoCliente().trim())
                .correoCliente(request.correoCliente().trim().toLowerCase(Locale.ROOT))
                .fechaEvento(request.fechaEvento())
                .horaInicio(request.horaInicio().trim())
                .horasAdicionales(request.horasAdicionales() != null ? request.horasAdicionales() : 0)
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
        ReservaAlquilerResponseDTO response = ReservaAlquilerResponseDTO.fromEntity(guardada);
        TransaccionUtil.ejecutarDespuesDeCommit(() -> emailService.enviarConfirmacionReservaAlquiler(response));
        log.info("Reserva de alquiler creada: {} (modalidad={}, pagado={})", guardada.getCodigoReserva(), modalidadFinal, montoPagado);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public ReservaAlquilerResponseDTO consultarReservaPublica(String codigoReserva, String documento) {
        if (codigoReserva == null || codigoReserva.isBlank() || documento == null || documento.isBlank()) {
            throw new IllegalArgumentException("El código de reserva y el número de documento son obligatorios.");
        }
        ReservaAlquiler reserva = reservaRepository
                .findByCodigoReservaIgnoreCaseAndDocumentoCliente(codigoReserva.trim(), documento.trim())
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "No se encontró una reserva con el código y documento proporcionados."
                ));
        return ReservaAlquilerResponseDTO.fromEntity(reserva);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaqueteAlquilerDTO> listarTodosPaquetes() {
        return paqueteRepository.findAllByOrderByOrdenVisualAscIdAsc().stream()
                .map(PaqueteAlquilerDTO::fromEntity)
                .toList();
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

        PaqueteAlquiler entidad = PaqueteAlquiler.builder()
                .codigo(codigo)
                .nombre(request.nombre().trim())
                .categoria(request.categoria())
                .descripcion(request.descripcion() != null ? request.descripcion().trim() : null)
                .imagenUrl(normalizarTextoOpcional(request.imagenUrl()))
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
        entidad.setImagenUrl(normalizarTextoOpcional(request.imagenUrl()));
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
    @Transactional
    public ReservaAlquilerResponseDTO actualizarReservaAdmin(Long id, ReservaAlquilerAdminUpdateDTO request) {
        ReservaAlquiler reserva = reservaRepository.findWithItemsById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva de alquiler no encontrada con ID: " + id));

        if (request.estado() != null) {
            reserva.setEstado(request.estado());
        }
        if (request.totalEstimado() != null) {
            reserva.setTotalEstimado(request.totalEstimado().setScale(2, RoundingMode.HALF_UP));
        }
        if (request.montoPagado() != null) {
            reserva.setMontoPagado(request.montoPagado().setScale(2, RoundingMode.HALF_UP));
        }
        if (reserva.getTotalEstimado().compareTo(BigDecimal.ZERO) > 0
                && reserva.getMontoPagado().compareTo(reserva.getTotalEstimado()) > 0) {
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
            if (!METODOS_PAGO_ONLINE.contains(metodo)) {
                throw new ReglaNegocioException("Método de pago no habilitado para reservas en línea: " + rawMetodo);
            }
            return metodo;
        } catch (IllegalArgumentException ex) {
            throw new ReglaNegocioException("Método de pago inválido: " + rawMetodo);
        }
    }

    private String generarCodigoReservaUnico() {
        String fecha = LocalDate.now().format(FECHA_CODIGO_FMT);
        for (int intento = 0; intento < 10; intento++) {
            StringBuilder sufijo = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                sufijo.append(ALFABETO_CODIGO.charAt(SECURE_RANDOM.nextInt(ALFABETO_CODIGO.length())));
            }
            String candidato = "ALQ-" + fecha + "-" + sufijo;
            if (!reservaRepository.existsByCodigoReserva(candidato)) {
                return candidato;
            }
        }
        return "ALQ-" + fecha + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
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
