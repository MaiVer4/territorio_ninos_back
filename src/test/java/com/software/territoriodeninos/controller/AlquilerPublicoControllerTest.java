package com.software.territoriodeninos.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.exception.GlobalExceptionHandler;
import com.software.territoriodeninos.security.TiendaRateLimitService;
import com.software.territoriodeninos.service.AlquilerService;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AlquilerPublicoControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Mock
    private AlquilerService alquilerService;

    @InjectMocks
    private AlquilerPublicoController alquilerPublicoController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(alquilerPublicoController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void obtenerConfiguracionYCatalogo_retornan200() throws Exception {
        TiendaConfigPublicaDTO cfg = new TiendaConfigPublicaDTO(
                "Territorio", "Diversión", "Cra 14", "Armenia", "310",
                "9am-8pm", "@tdn", "fb", "https://maps", true, "Miércoles", "2x1", 50, "Seguridad"
        );
        PaqueteAlquilerDTO pkg = new PaqueteAlquilerDTO(
                1L, "toro", "Toro Mecánico", CategoriaAlquiler.MECANICO_RETO,
                "Desc", "/images/toro.webp", new BigDecimal("650000"), false,
                4, 1, true, true, "Popular", 1, true
        );
        when(alquilerService.obtenerConfiguracionPublica()).thenReturn(cfg);
        when(alquilerService.obtenerCatalogoPublico()).thenReturn(List.of(pkg));

        mockMvc.perform(get("/api/tienda/configuracion"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreComercial", is("Territorio")));

        mockMvc.perform(get("/api/tienda/alquileres/catalogo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].codigo", is("toro")));
    }

    @Test
    void crearReservaAlquiler_conIdempotencyKeyYRateLimit429() throws Exception {
        ReservaAlquilerRequestDTO req = new ReservaAlquilerRequestDTO(
                "Laura Gómez", "1094999111", "3188223667", "laura@test.com",
                LocalDate.now().plusDays(5), "14:00", 0, "Armenia", "Barrio Granada Cra 14",
                "Obs", ModalidadPagoAlquiler.ANTICIPO, "NEQUI", "TX-1",
                List.of(new ItemReservaAlquilerRequestDTO(8L, 1)), null
        );
        ReservaAlquilerResponseDTO resp = new ReservaAlquilerResponseDTO(
                1L, "ALQ-20261129-ABCD", "Laura Gómez", "1094999111", "3188223667",
                "laura@test.com", req.fechaEvento(), "14:00", 0, "Armenia",
                "Barrio Granada Cra 14", "Obs", ModalidadPagoAlquiler.ANTICIPO,
                MetodoPago.NEQUI, "TX-1", 50, new BigDecimal("650000.00"),
                new BigDecimal("325000.00"), new BigDecimal("325000.00"),
                false, false, EstadoReservaAlquiler.PENDIENTE, null, LocalDateTime.now(), List.of()
        );
        when(alquilerService.crearReservaPublica(any(ReservaAlquilerRequestDTO.class), eq("idem-alq-1")))
                .thenReturn(resp);

        alquilerPublicoController.setRateLimitService(new TiendaRateLimitService());

        for (int i = 0; i < TiendaRateLimitService.MAX_COMPRAS_POR_MINUTO; i++) {
            mockMvc.perform(post("/api/tienda/alquileres/reservar")
                            .header("Idempotency-Key", "idem-alq-1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.codigoReserva", is("ALQ-20261129-ABCD")));
        }

        mockMvc.perform(post("/api/tienda/alquileres/reservar")
                        .header("Idempotency-Key", "idem-alq-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void consultarReservaAlquiler_retorna200() throws Exception {
        ReservaAlquilerResponseDTO resp = new ReservaAlquilerResponseDTO(
                1L, "ALQ-1", "Laura Gómez", "1094999111", "3188223667",
                "laura@test.com", LocalDate.now().plusDays(5), "14:00", 0, "Armenia",
                "Dir", null, ModalidadPagoAlquiler.POR_COTIZAR, null, null, 50,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                false, true, EstadoReservaAlquiler.PENDIENTE, null, LocalDateTime.now(), List.of()
        );
        when(alquilerService.consultarReservaPublica("ALQ-1", "1094999111")).thenReturn(resp);

        mockMvc.perform(get("/api/tienda/alquileres/consultar")
                        .param("codigoReserva", "ALQ-1")
                        .param("documento", "1094999111"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigoReserva", is("ALQ-1")));
    }
}
