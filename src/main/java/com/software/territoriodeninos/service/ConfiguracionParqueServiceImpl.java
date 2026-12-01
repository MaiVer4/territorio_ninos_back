package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ConfiguracionParqueDTO;
import com.software.territoriodeninos.entity.ConfiguracionParque;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.ConfiguracionParqueRepository;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfiguracionParqueServiceImpl implements ConfiguracionParqueService {

    private final ConfiguracionParqueRepository repository;
    private OperacionWebSocketPublisher webSocketPublisher;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    public void setWebSocketPublisher(OperacionWebSocketPublisher webSocketPublisher) {
        this.webSocketPublisher = webSocketPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public ConfiguracionParqueDTO obtenerConfiguracion() {
        return repository.findFirstByOrderByIdAsc()
                .map(this::mapToDTO)
                .orElseGet(() -> mapToDTO(construirEntidadPorDefecto()));
    }

    @Override
    @Transactional
    public ConfiguracionParqueDTO actualizarConfiguracion(ConfiguracionParqueDTO dto) {
        ConfiguracionParque config = obtenerOCrearConfiguracion();

        String nombreParque = dto.getNombreParque() != null && !dto.getNombreParque().isBlank()
                ? dto.getNombreParque()
                : dto.getNombreComercial();
        config.setNombreParque(nombreParque);
        config.setNombreComercial(dto.getNombreComercial() != null ? dto.getNombreComercial() : nombreParque);
        config.setRazonSocial(dto.getRazonSocial());
        config.setNit(dto.getNit());
        config.setDireccion(dto.getDireccion());
        config.setTelefono(dto.getTelefono());
        config.setCiudad(dto.getCiudad());
        config.setPoliticasSeguridad(dto.getPoliticasSeguridad());
        config.setAnchoPapelMm(dto.getAnchoPapelMm() != null ? dto.getAnchoPapelMm() : 80);
        config.setMensajePie(dto.getMensajePie());
        if (dto.getPieTicketLegal() != null && !dto.getPieTicketLegal().isBlank()) {
            config.setPieTicketLegal(dto.getPieTicketLegal());
        } else if (config.getPieTicketLegal() == null || config.getPieTicketLegal().isBlank()) {
            config.setPieTicketLegal(dto.getPoliticasSeguridad());
        }
        config.setTiempoGraciaGeneralSegundos(dto.getTiempoGraciaGeneralSegundos());
        if (dto.getAplicaImpuesto() != null) {
            config.setAplicaImpuesto(dto.getAplicaImpuesto());
        }
        if (dto.getPorcentajeImpuesto() != null) {
            config.setPorcentajeImpuesto(dto.getPorcentajeImpuesto().setScale(2, RoundingMode.HALF_UP));
        }
        if (dto.getEslogan() != null && !dto.getEslogan().isBlank()) {
            config.setEslogan(dto.getEslogan().trim());
        }
        if (dto.getHorarioAtencion() != null && !dto.getHorarioAtencion().isBlank()) {
            config.setHorarioAtencion(dto.getHorarioAtencion().trim());
        }
        if (dto.getInstagramHandle() != null) {
            config.setInstagramHandle(dto.getInstagramHandle().trim());
        }
        if (dto.getFacebookHandle() != null) {
            config.setFacebookHandle(dto.getFacebookHandle().trim());
        }
        if (dto.getGoogleMapsUrl() != null && !dto.getGoogleMapsUrl().isBlank()) {
            config.setGoogleMapsUrl(validarGoogleMapsUrl(dto.getGoogleMapsUrl().trim()));
        }
        if (dto.getPromoMiercolesActiva() != null) {
            config.setPromoMiercolesActiva(dto.getPromoMiercolesActiva());
        }
        if (dto.getPromoMiercolesTitulo() != null && !dto.getPromoMiercolesTitulo().isBlank()) {
            config.setPromoMiercolesTitulo(dto.getPromoMiercolesTitulo().trim());
        }
        if (dto.getPromoMiercolesDetalle() != null && !dto.getPromoMiercolesDetalle().isBlank()) {
            config.setPromoMiercolesDetalle(dto.getPromoMiercolesDetalle().trim());
        }
        if (dto.getPorcentajeAnticipoAlquiler() != null) {
            config.setPorcentajeAnticipoAlquiler(dto.getPorcentajeAnticipoAlquiler());
        }

        ConfiguracionParque guardada = repository.save(config);
        log.info("Configuración general del parque actualizada");
        publicarConfiguracionDespuesDeCommit();
        return mapToDTO(guardada);
    }

    private void publicarConfiguracionDespuesDeCommit() {
        if (webSocketPublisher == null) {
            return;
        }
        com.software.territoriodeninos.util.TransaccionUtil.ejecutarDespuesDeCommit(webSocketPublisher::publicarConfiguracionActualizada);
    }

    private ConfiguracionParque obtenerOCrearConfiguracion() {
        return repository.findFirstByOrderByIdAsc()
                .orElseGet(this::crearConfiguracionPorDefecto);
    }

    private ConfiguracionParque construirEntidadPorDefecto() {
        return ConfiguracionParque.builder()
                .nombreParque("Territorio de Niños")
                .nombreComercial("Territorio de Niños")
                .razonSocial("Territorio de Niños S.A.S.")
                .nit("901.458.789-2")
                .direccion("Frente al Estadio Centenario")
                .telefono("+57 318 822 3667")
                .ciudad("Armenia, Quindío")
                .politicasSeguridad("Uso obligatorio de medias antideslizantes.\nProhibido el ingreso de alimentos y bebidas.\nEl parque no se hace responsable por objetos olvidados.")
                .anchoPapelMm(80)
                .mensajePie("¡Gracias por su visita a Territorio de Niños!")
                .pieTicketLegal("Territorio de Niños S.A.S. - El cuidado de los menores es responsabilidad del acudiente. Boleto válido únicamente para el día de emisión.")
                .tiempoGraciaGeneralSegundos(60)
                .aplicaImpuesto(true)
                .porcentajeImpuesto(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .eslogan("Inflamos tu Diversión")
                .horarioAtencion("Lunes a Domingo · 2:00 PM a 9:00 PM")
                .instagramHandle("@_territorio.de.ninos_")
                .facebookHandle("territorio.de.ninos_")
                .googleMapsUrl("https://maps.google.com/?q=Estadio+Centenario+Armenia+Quindio")
                .promoMiercolesActiva(true)
                .promoMiercolesTitulo("¡Miércoles 2x1 en todas nuestras atracciones!")
                .promoMiercolesDetalle("Los miércoles te diviertes el doble en atracciones disponibles y disfrutas súper descuentos en todo nuestro Mall de Comidas. Aplica únicamente para consumo en punto físico. Sujeto a condiciones climáticas.")
                .porcentajeAnticipoAlquiler(50)
                .build();
    }

    private String validarGoogleMapsUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw new ReglaNegocioException("La URL de Google Maps debe utilizar protocolo HTTPS.");
            }
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
            String path = uri.getPath() != null ? uri.getPath().toLowerCase(Locale.ROOT) : "";
            boolean valido = "maps.google.com".equals(host)
                    || "maps.app.goo.gl".equals(host)
                    || (("www.google.com".equals(host) || "google.com".equals(host)) && path.startsWith("/maps"))
                    || ("goo.gl".equals(host) && path.startsWith("/maps"));
            if (!valido) {
                throw new ReglaNegocioException("La URL proporcionada no corresponde a un enlace válido de Google Maps.");
            }
            return url;
        } catch (IllegalArgumentException ex) {
            throw new ReglaNegocioException("Formato inválido para la URL de Google Maps.");
        }
    }

    private ConfiguracionParque crearConfiguracionPorDefecto() {
        ConfiguracionParque defaultConf = construirEntidadPorDefecto();
        if (transactionManager == null) {
            return repository.save(defaultConf);
        }
        try {
            TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
            requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            ConfiguracionParque creada = requiresNewTx.execute(status -> repository.save(defaultConf));
            return creada != null ? creada : defaultConf;
        } catch (DataIntegrityViolationException ex) {
            log.warn("Creación concurrente de configuración por defecto detectada; consultando registro singleton.");
            return repository.findFirstByOrderByIdAsc().orElse(defaultConf);
        }
    }

    private ConfiguracionParqueDTO mapToDTO(ConfiguracionParque c) {
        String nombreComercial = c.getNombreComercial() != null ? c.getNombreComercial() : c.getNombreParque();
        String pieTicketLegal = c.getPieTicketLegal() != null ? c.getPieTicketLegal() : c.getPoliticasSeguridad();
        return ConfiguracionParqueDTO.builder()
                .id(c.getId())
                .nombreParque(c.getNombreParque())
                .nombreComercial(nombreComercial)
                .razonSocial(c.getRazonSocial())
                .nit(c.getNit())
                .direccion(c.getDireccion())
                .telefono(c.getTelefono())
                .ciudad(c.getCiudad())
                .politicasSeguridad(c.getPoliticasSeguridad())
                .anchoPapelMm(c.getAnchoPapelMm())
                .mensajePie(c.getMensajePie())
                .pieTicketLegal(pieTicketLegal)
                .tiempoGraciaGeneralSegundos(c.getTiempoGraciaGeneralSegundos())
                .aplicaImpuesto(c.getAplicaImpuesto() != null ? c.getAplicaImpuesto() : true)
                .porcentajeImpuesto(c.getPorcentajeImpuesto() != null ? c.getPorcentajeImpuesto().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .eslogan(c.getEslogan() != null ? c.getEslogan() : "Inflamos tu Diversión")
                .horarioAtencion(c.getHorarioAtencion() != null ? c.getHorarioAtencion() : "Lunes a Domingo · 2:00 PM a 9:00 PM")
                .instagramHandle(c.getInstagramHandle() != null ? c.getInstagramHandle() : "@_territorio.de.ninos_")
                .facebookHandle(c.getFacebookHandle() != null ? c.getFacebookHandle() : "territorio.de.ninos_")
                .googleMapsUrl(c.getGoogleMapsUrl() != null ? c.getGoogleMapsUrl() : "https://maps.google.com/?q=Estadio+Centenario+Armenia+Quindio")
                .promoMiercolesActiva(c.getPromoMiercolesActiva() != null ? c.getPromoMiercolesActiva() : true)
                .promoMiercolesTitulo(c.getPromoMiercolesTitulo() != null ? c.getPromoMiercolesTitulo() : "¡Miércoles 2x1 en todas nuestras atracciones!")
                .promoMiercolesDetalle(c.getPromoMiercolesDetalle() != null ? c.getPromoMiercolesDetalle() : "Los miércoles te diviertes el doble en atracciones disponibles y disfrutas súper descuentos en todo nuestro Mall de Comidas. Aplica únicamente para consumo en punto físico. Sujeto a condiciones climáticas.")
                .porcentajeAnticipoAlquiler(c.getPorcentajeAnticipoAlquiler() != null ? c.getPorcentajeAnticipoAlquiler() : 50)
                .build();
    }
}
