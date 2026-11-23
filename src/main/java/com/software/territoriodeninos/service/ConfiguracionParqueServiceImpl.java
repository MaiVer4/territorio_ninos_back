package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ConfiguracionParqueDTO;
import com.software.territoriodeninos.entity.ConfiguracionParque;
import com.software.territoriodeninos.repository.ConfiguracionParqueRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfiguracionParqueServiceImpl implements ConfiguracionParqueService {

    private final ConfiguracionParqueRepository repository;
    private OperacionWebSocketPublisher webSocketPublisher;

    @Autowired(required = false)
    public void setWebSocketPublisher(OperacionWebSocketPublisher webSocketPublisher) {
        this.webSocketPublisher = webSocketPublisher;
    }

    @Override
    @Transactional(readOnly = true)
    public ConfiguracionParqueDTO obtenerConfiguracion() {
        return mapToDTO(obtenerOCrearConfiguracion());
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

        ConfiguracionParque guardada = repository.save(config);
        log.info("Configuración general del parque actualizada");
        publicarConfiguracionDespuesDeCommit();
        return mapToDTO(guardada);
    }

    private void publicarConfiguracionDespuesDeCommit() {
        if (webSocketPublisher == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    webSocketPublisher.publicarConfiguracionActualizada();
                }
            });
        } else {
            webSocketPublisher.publicarConfiguracionActualizada();
        }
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
                .direccion("Av. Bolívar # 14N-55")
                .telefono("+57 310 456 7890")
                .ciudad("Armenia, Quindío")
                .politicasSeguridad("Uso obligatorio de medias antideslizantes.\nProhibido el ingreso de alimentos y bebidas.\nEl parque no se hace responsable por objetos olvidados.")
                .anchoPapelMm(80)
                .mensajePie("¡Gracias por su visita a Territorio de Niños!")
                .pieTicketLegal("Territorio de Niños S.A.S. - El cuidado de los menores es responsabilidad del acudiente. Boleto válido únicamente para el día de emisión.")
                .tiempoGraciaGeneralSegundos(60)
                .aplicaImpuesto(true)
                .porcentajeImpuesto(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    private ConfiguracionParque crearConfiguracionPorDefecto() {
        ConfiguracionParque defaultConf = construirEntidadPorDefecto();
        try {
            return repository.save(defaultConf);
        } catch (DataAccessException ex) {
            log.warn("No se pudo persistir configuración por defecto (se reintenta lectura o se retorna default en memoria): {}", ex.getMessage());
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
                .build();
    }
}
