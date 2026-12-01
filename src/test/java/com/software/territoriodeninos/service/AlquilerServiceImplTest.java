package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ConfiguracionParqueDTO;
import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.entity.PaqueteAlquiler;
import com.software.territoriodeninos.entity.ReservaAlquiler;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.PaqueteAlquilerRepository;
import com.software.territoriodeninos.repository.ReservaAlquilerRepository;
import com.software.territoriodeninos.util.CategoriaAlquiler;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import com.software.territoriodeninos.util.MetodoPago;
import com.software.territoriodeninos.util.ModalidadPagoAlquiler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlquilerServiceImplTest {

    @Mock
    private PaqueteAlquilerRepository paqueteRepository;

    @Mock
    private ReservaAlquilerRepository reservaRepository;

    @Mock
    private ConfiguracionParqueService configuracionParqueService;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private AlquilerServiceImpl alquilerService;

    private PaqueteAlquiler toro;
    private PaqueteAlquiler jumping;

    @BeforeEach
    void setUp() {
        toro = PaqueteAlquiler.builder()
                .id(8L)
                .codigo("toro-mecanico")
                .nombre("Toro Mecánico")
                .categoria(CategoriaAlquiler.MECANICO_RETO)
                .precio(new BigDecimal("650000.00"))
                .bajoCotizacion(false)
                .activo(true)
                .build();

        jumping = PaqueteAlquiler.builder()
                .id(13L)
                .codigo("jumping")
                .nombre("Jumping (Bungee Trampolín)")
                .categoria(CategoriaAlquiler.ATRACCION_ESPECIAL)
                .precio(null)
                .bajoCotizacion(true)
                .activo(true)
                .build();
    }

    @Test
    void crearReservaPublica_anticipo50PorCientoEnArmenia_calculaTotalesYNoCotizaTransporte() {
        when(paqueteRepository.findAllById(List.of(8L))).thenReturn(List.of(toro));
        when(configuracionParqueService.obtenerConfiguracion()).thenReturn(
                ConfiguracionParqueDTO.builder().porcentajeAnticipoAlquiler(50).build()
        );
        when(reservaRepository.existsByCodigoReserva(any())).thenReturn(false);
        when(reservaRepository.save(any(ReservaAlquiler.class))).thenAnswer(inv -> {
            ReservaAlquiler r = inv.getArgument(0);
            r.setId(1L);
            return r;
        });

        ReservaAlquilerRequestDTO req = new ReservaAlquilerRequestDTO(
                "Laura Gómez", "1094999111", "3188223667", "laura@test.com",
                LocalDate.now().plusDays(5), "14:00", 0, "Armenia", "Barrio Granada Cra 14",
                "Jardín amplio", ModalidadPagoAlquiler.ANTICIPO, "NEQUI", "TX-NEQUI-123",
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );

        ReservaAlquilerResponseDTO res = alquilerService.crearReservaPublica(req);

        assertNotNull(res.codigoReserva());
        assertEquals(0, new BigDecimal("650000.00").compareTo(res.totalEstimado()));
        assertEquals(0, new BigDecimal("325000.00").compareTo(res.montoPagado()));
        assertEquals(0, new BigDecimal("325000.00").compareTo(res.saldoPendiente()));
        assertFalse(res.requiereCotizacionTransporte());
        assertFalse(res.requiereCotizacionItems());
        assertEquals(MetodoPago.NEQUI, res.metodoPago());
        verify(emailService, times(1)).enviarConfirmacionReservaAlquiler(any());
    }

    @Test
    void crearReservaPublica_fueraDeArmeniaYSoloBajoCotizacion_marcaFlagsYPermiteSinPago() {
        when(paqueteRepository.findAllById(List.of(13L))).thenReturn(List.of(jumping));
        when(configuracionParqueService.obtenerConfiguracion()).thenReturn(
                ConfiguracionParqueDTO.builder().porcentajeAnticipoAlquiler(50).build()
        );
        when(reservaRepository.existsByCodigoReserva(any())).thenReturn(false);
        when(reservaRepository.save(any(ReservaAlquiler.class))).thenAnswer(inv -> inv.getArgument(0));

        ReservaAlquilerRequestDTO req = new ReservaAlquilerRequestDTO(
                "Carlos Pérez", "1094888222", "3001112233", "carlos@test.com",
                LocalDate.now().plusDays(10), "15:00", 2, "Salento", "Finca El Ocaso",
                null, ModalidadPagoAlquiler.TOTAL, null, null,
                List.of(new ItemReservaAlquilerRequestDTO(13L, 1)), ""
        );

        ReservaAlquilerResponseDTO res = alquilerService.crearReservaPublica(req);

        assertEquals(ModalidadPagoAlquiler.POR_COTIZAR, res.modalidadPago());
        assertEquals(0, BigDecimal.ZERO.compareTo(res.montoPagado()));
        assertTrue(res.requiereCotizacionTransporte());
        assertTrue(res.requiereCotizacionItems());
    }

    @Test
    void crearReservaPublica_honeypotOFechaPasada_lanzaExcepcion() {
        ReservaAlquilerRequestDTO reqHoneypot = new ReservaAlquilerRequestDTO(
                "Bot", "123", "300", "bot@test.com",
                LocalDate.now().plusDays(1), "14:00", 0, "Armenia", "Dir",
                null, ModalidadPagoAlquiler.POR_COTIZAR, null, null,
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), "http://spam.com"
        );
        assertThrows(ReglaNegocioException.class, () -> alquilerService.crearReservaPublica(reqHoneypot));

        ReservaAlquilerRequestDTO reqPasado = new ReservaAlquilerRequestDTO(
                "Ana", "12345", "3001112233", "ana@test.com",
                LocalDate.now().minusDays(1), "14:00", 0, "Armenia", "Dir 123",
                null, ModalidadPagoAlquiler.POR_COTIZAR, null, null,
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );
        assertThrows(ReglaNegocioException.class, () -> alquilerService.crearReservaPublica(reqPasado));
    }

    @Test
    void actualizarReservaAdmin_recalculaSaldoPendienteYEstado() {
        ReservaAlquiler existente = ReservaAlquiler.builder()
                .id(5L)
                .codigoReserva("ALQ-20261126-ABCD")
                .totalEstimado(new BigDecimal("650000.00"))
                .montoPagado(new BigDecimal("325000.00"))
                .saldoPendiente(new BigDecimal("325000.00"))
                .estado(EstadoReservaAlquiler.PENDIENTE)
                .build();
        when(reservaRepository.findWithItemsById(5L)).thenReturn(Optional.of(existente));
        when(reservaRepository.save(any(ReservaAlquiler.class))).thenAnswer(inv -> inv.getArgument(0));

        ReservaAlquilerResponseDTO res = alquilerService.actualizarReservaAdmin(
                5L,
                new ReservaAlquilerAdminUpdateDTO(
                        EstadoReservaAlquiler.CONFIRMADA,
                        new BigDecimal("720000.00"),
                        null,
                        "Incluye transporte Salento $70.000"
                )
        );

        assertEquals(EstadoReservaAlquiler.CONFIRMADA, res.estado());
        assertEquals(0, new BigDecimal("720000.00").compareTo(res.totalEstimado()));
        assertEquals(0, new BigDecimal("395000.00").compareTo(res.saldoPendiente()));
        assertEquals("Incluye transporte Salento $70.000", res.notasAdmin());
    }

    @Test
    void crearReservaPublica_conIdempotencyKeyExistente_retornaReservaSinDuplicarYRechazaMismatch() {
        String keyValida = "idem-alquiler-key-0001";
        LocalDate fechaEvento = LocalDate.now().plusDays(5);
        String fingerprint = com.software.territoriodeninos.util.IdempotencyUtil.calcularFingerprint(
                "1094999111", "laura@test.com", String.valueOf(fechaEvento), "ANTICIPO", "8:1"
        );
        ReservaAlquiler existente = ReservaAlquiler.builder()
                .id(44L)
                .codigoReserva("ALQ-20261129-XYZ1")
                .idempotencyKey(keyValida)
                .idempotencyFingerprint(fingerprint)
                .nombreCliente("Laura Gómez")
                .documentoCliente("1094999111")
                .telefonoCliente("3188223667")
                .correoCliente("laura@test.com")
                .fechaEvento(fechaEvento)
                .horaInicio("14:00")
                .municipio("Armenia")
                .direccionEvento("Cra 14")
                .modalidadPago(ModalidadPagoAlquiler.ANTICIPO)
                .totalEstimado(new BigDecimal("650000.00"))
                .montoPagado(new BigDecimal("325000.00"))
                .saldoPendiente(new BigDecimal("325000.00"))
                .estado(EstadoReservaAlquiler.PENDIENTE)
                .notasAdmin("Nota interna privada")
                .build();
        when(reservaRepository.findByIdempotencyKey(keyValida)).thenReturn(Optional.of(existente));

        ReservaAlquilerRequestDTO req = new ReservaAlquilerRequestDTO(
                "Laura Gómez", "1094999111", "3188223667", "laura@test.com",
                fechaEvento, "14:00", 0, "Armenia", "Barrio Granada Cra 14",
                null, ModalidadPagoAlquiler.ANTICIPO, "NEQUI", "TX-NEQUI-123",
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );

        ReservaAlquilerResponseDTO res = alquilerService.crearReservaPublica(req, keyValida);

        assertEquals("ALQ-20261129-XYZ1", res.codigoReserva());
        assertNull(res.notasAdmin());
        verify(reservaRepository, never()).save(any());
        verify(emailService, never()).enviarConfirmacionReservaAlquiler(any());

        ReservaAlquilerRequestDTO reqOtroCliente = new ReservaAlquilerRequestDTO(
                "Atacante", "9999999999", "3000000000", "otro@test.com",
                fechaEvento, "14:00", 0, "Armenia", "Otra Dir",
                null, ModalidadPagoAlquiler.ANTICIPO, "NEQUI", "TX-2",
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );
        assertThrows(ConflictoException.class, () -> alquilerService.crearReservaPublica(reqOtroCliente, keyValida));
        assertThrows(ReglaNegocioException.class, () -> alquilerService.crearReservaPublica(req, "corta"));
    }

    @Test
    void crearReservaPublica_pagoSimuladoDeshabilitado_noAcreditaPagoYDejaSaldoTotal() {
        alquilerService.setPagoSimuladoHabilitado(false);
        when(paqueteRepository.findAllById(List.of(8L))).thenReturn(List.of(toro));
        when(configuracionParqueService.obtenerConfiguracion()).thenReturn(
                ConfiguracionParqueDTO.builder().porcentajeAnticipoAlquiler(50).build()
        );
        when(reservaRepository.existsByCodigoReserva(any())).thenReturn(false);
        when(reservaRepository.save(any(ReservaAlquiler.class))).thenAnswer(inv -> inv.getArgument(0));

        ReservaAlquilerRequestDTO req = new ReservaAlquilerRequestDTO(
                "Laura Gómez", "1094999111", "3188223667", "laura@test.com",
                LocalDate.now().plusDays(5), "14:00", 2, "Armenia", "Barrio Granada Cra 14",
                null, ModalidadPagoAlquiler.TOTAL, "NEQUI", null,
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );

        ReservaAlquilerResponseDTO res = alquilerService.crearReservaPublica(req, null);

        assertTrue(res.codigoReserva().matches("^ALQ-\\d{8}-[A-Z0-9]{10}$"));
        assertEquals(0, BigDecimal.ZERO.compareTo(res.montoPagado()));
        assertEquals(0, new BigDecimal("650000.00").compareTo(res.saldoPendiente()));
        assertEquals(EstadoReservaAlquiler.PENDIENTE, res.estado());
        assertTrue(res.requiereCotizacionItems());
    }

    @Test
    void actualizarReservaAdmin_transicionInvalidaOMontoMayorQueCero_lanzaExcepcion() {
        ReservaAlquiler pendiente = ReservaAlquiler.builder()
                .id(11L)
                .codigoReserva("ALQ-20261201-ABCDEFGHIJ")
                .totalEstimado(BigDecimal.ZERO)
                .montoPagado(BigDecimal.ZERO)
                .saldoPendiente(BigDecimal.ZERO)
                .estado(EstadoReservaAlquiler.PENDIENTE)
                .build();
        when(reservaRepository.findWithItemsById(11L)).thenReturn(Optional.of(pendiente));

        assertThrows(ConflictoException.class, () -> alquilerService.actualizarReservaAdmin(
                11L, new ReservaAlquilerAdminUpdateDTO(EstadoReservaAlquiler.FINALIZADA, null, null, null)
        ));

        assertThrows(ReglaNegocioException.class, () -> alquilerService.actualizarReservaAdmin(
                11L, new ReservaAlquilerAdminUpdateDTO(null, BigDecimal.ZERO, new BigDecimal("100.00"), null)
        ));
    }

    @Test
    void actualizarReservaAdmin_estadoTerminal_lanzaConflicto() {
        ReservaAlquiler cancelada = ReservaAlquiler.builder()
                .id(9L)
                .codigoReserva("ALQ-CANC")
                .totalEstimado(new BigDecimal("100000.00"))
                .montoPagado(BigDecimal.ZERO)
                .saldoPendiente(new BigDecimal("100000.00"))
                .estado(EstadoReservaAlquiler.CANCELADA)
                .build();
        ReservaAlquiler finalizada = ReservaAlquiler.builder()
                .id(10L)
                .codigoReserva("ALQ-FIN")
                .totalEstimado(new BigDecimal("100000.00"))
                .montoPagado(new BigDecimal("100000.00"))
                .saldoPendiente(BigDecimal.ZERO)
                .estado(EstadoReservaAlquiler.FINALIZADA)
                .build();
        when(reservaRepository.findWithItemsById(9L)).thenReturn(Optional.of(cancelada));
        when(reservaRepository.findWithItemsById(10L)).thenReturn(Optional.of(finalizada));

        assertThrows(ConflictoException.class, () -> alquilerService.actualizarReservaAdmin(
                9L, new ReservaAlquilerAdminUpdateDTO(EstadoReservaAlquiler.CONFIRMADA, null, null, null)
        ));
        assertThrows(ConflictoException.class, () -> alquilerService.actualizarReservaAdmin(
                10L, new ReservaAlquilerAdminUpdateDTO(EstadoReservaAlquiler.CANCELADA, null, null, null)
        ));
    }

    @Test
    void crearPaquete_imagenUrlInvalida_lanzaReglaNegocioYConsultarVacioLanzaReglaNegocio() {
        PaqueteAlquilerRequestDTO req = new PaqueteAlquilerRequestDTO(
                "toro", "Toro", CategoriaAlquiler.MECANICO_RETO, "Desc",
                "javascript:alert(1)", new BigDecimal("500000"), false,
                4, 1, true, false, null, 1, true
        );
        when(paqueteRepository.existsByCodigoIgnoreCase("toro")).thenReturn(false);

        assertThrows(ReglaNegocioException.class, () -> alquilerService.crearPaquete(req));
        assertThrows(ReglaNegocioException.class, () -> alquilerService.consultarReservaPublica("", "123"));
    }
}
