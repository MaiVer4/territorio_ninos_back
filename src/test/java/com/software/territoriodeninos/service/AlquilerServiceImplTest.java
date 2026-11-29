package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ConfiguracionParqueDTO;
import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.entity.PaqueteAlquiler;
import com.software.territoriodeninos.entity.ReservaAlquiler;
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
}
