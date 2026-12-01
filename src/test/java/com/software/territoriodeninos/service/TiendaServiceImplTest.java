package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.tienda.CatalogoAtraccionOnlineDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineRequestDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineResponseDTO;
import com.software.territoriodeninos.dto.tienda.ItemCompraOnlineDTO;
import com.software.territoriodeninos.dto.tienda.WebhookPagoTiendaResponseDTO;
import com.software.territoriodeninos.entity.*;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.repository.*;
import com.software.territoriodeninos.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TiendaServiceImplTest - Pruebas unitarias de lógica de negocio para compras online")
class TiendaServiceImplTest {

    @Mock
    private AtraccionRepository atraccionRepository;
    @Mock
    private TarifaTiempoRepository tarifaTiempoRepository;
    @Mock
    private TarifaEventoRepository tarifaEventoRepository;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private MenorRepository menorRepository;
    @Mock
    private VentaRepository ventaRepository;
    @Mock
    private DetalleVentaRepository detalleVentaRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private AuditoriaTicketRepository auditoriaTicketRepository;
    @Mock
    private ConfiguracionParqueRepository configuracionParqueRepository;
    @Mock
    private EmailService emailService;
    @Mock
    private SesionJuegoRepository sesionJuegoRepository;
    @Mock
    private EstimadorIngresoService estimadorIngresoService;
    @Mock
    private AtraccionService atraccionService;

    @InjectMocks
    private TiendaServiceImpl tiendaService;

    private Atraccion atraccionActiva;
    private Cliente clienteExistente;
    private TarifaTiempo tarifaTiempo;

    @BeforeEach
    void setUp() {
        atraccionActiva = Atraccion.builder()
                .id(1L)
                .nombre("Piscina de Pelotas")
                .descripcion("Diversión segura")
                .tipo(TipoAtraccion.TEMPORIZADA)
                .estado(EstadoAtraccion.ACTIVO)
                .capacidadMaxima(20)
                .duracionMinutosBase(15)
                .tarifaMinuto(BigDecimal.valueOf(100))
                .edadMinima(3)
                .edadMaxima(10)
                .build();

        clienteExistente = Cliente.builder()
                .id(10L)
                .numeroDocumento("1098765432")
                .nombres("Carlos")
                .apellidos("Mendoza")
                .telefono("3101234567")
                .correo("carlos@gmail.com")
                .build();

        tarifaTiempo = TarifaTiempo.builder()
                .id(100L)
                .atraccion(atraccionActiva)
                .duracionMinutos(15)
                .precio(BigDecimal.valueOf(15000))
                .activo(true)
                .build();
    }

    @Test
    @DisplayName("obtenerCatalogoPublico - Mapea atracciones activas en batch sin N+1 e incluye porcentajeImpuesto")
    void obtenerCatalogoPublico_Exito() {
        ConfiguracionParque config = ConfiguracionParque.builder()
                .aplicaImpuesto(true)
                .porcentajeImpuesto(BigDecimal.valueOf(19))
                .build();
        when(atraccionRepository.findByEstadoInOrderByNombreAsc(List.of(EstadoAtraccion.ACTIVO)))
                .thenReturn(List.of(atraccionActiva));
        when(tarifaTiempoRepository.findByAtraccionIdInAndActivoTrueOrderByDuracionMinutosAsc(List.of(1L)))
                .thenReturn(List.of(tarifaTiempo));
        when(tarifaEventoRepository.findByAtraccionIdInAndActivoTrueOrderByIntentosAsc(List.of(1L)))
                .thenReturn(List.of());
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(config));

        List<CatalogoAtraccionOnlineDTO> catalogo = tiendaService.obtenerCatalogoPublico();

        assertEquals(1, catalogo.size());
        assertEquals("Piscina de Pelotas", catalogo.get(0).nombre());
        assertTrue(catalogo.get(0).disponibleParaCompra());
        assertEquals(1, catalogo.get(0).tarifasTiempo().size());
        assertEquals(BigDecimal.valueOf(19), catalogo.get(0).porcentajeImpuesto());
        verify(tarifaTiempoRepository, never()).findByAtraccionIdAndActivoTrue(any());
        verify(tarifaEventoRepository, never()).findByAtraccionIdAndActivoTrue(any());
    }

    @Test
    @DisplayName("procesarCompraOnline - Rechaza compra si honeypot contiene datos")
    void procesarCompraOnline_HoneypotLleno_LanzaExcepcion() {
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(), "http://bot-spam.com"
        );

        assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(req));
        verifyNoInteractions(ventaRepository);
    }

    @Test
    @DisplayName("procesarCompraOnline - Valida que la edad del menor no sea menor a la mínima permitida")
    void procesarCompraOnline_EdadMenorInvalida_LanzaExcepcion() {
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Bebe", 2, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(req));
        assertTrue(ex.getMessage().contains("no cumple con la edad mínima"));
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    @DisplayName("procesarCompraOnline - Procesa compra exitosamente sin sobrescribir cliente existente, emite tickets y audita")
    void procesarCompraOnline_Exito() {
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 2);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Otro Nombre", "Intruso", "3999999999",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));

        Menor menorMock = Menor.builder().id(20L).nombreCompleto("Lucas").edad(6).cliente(clienteExistente).build();
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas")).thenReturn(Optional.of(menorMock));

        Venta ventaMock = Venta.builder()
                .id(1L)
                .cliente(clienteExistente)
                .canalVenta(CanalVenta.ONLINE)
                .codigoOrden("ORD-12345")
                .subtotal(BigDecimal.valueOf(30000))
                .montoTotal(BigDecimal.valueOf(30000))
                .fechaVenta(LocalDateTime.now())
                .build();
        when(ventaRepository.save(any(Venta.class))).thenReturn(ventaMock);

        DetalleVenta detalleMock = DetalleVenta.builder().id(5L).venta(ventaMock).atraccion(atraccionActiva).build();
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenReturn(detalleMock);

        when(ticketRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        CompraOnlineResponseDTO response = tiendaService.procesarCompraOnline(req);

        assertNotNull(response);
        assertEquals("carlos@gmail.com", response.clienteCorreo());
        assertEquals("Carlos", clienteExistente.getNombres());
        assertEquals("3101234567", clienteExistente.getTelefono());
        verify(clienteRepository, never()).save(any(Cliente.class));
        assertEquals(2, response.tickets().size());
        assertEquals(EstadoVenta.PAGADO, response.estadoVenta());
        assertEquals("Lucas", response.tickets().get(0).menorNombre());
        verify(emailService, times(1)).enviarBoletasCompraOnline(any(), any(), any(), any(), any(), any(), any(), any());
        verify(auditoriaTicketRepository, times(1)).saveAll(argThat(lista -> {
            int count = 0;
            for (AuditoriaTicket ignored : lista) count++;
            return count == 2;
        }));
        verify(atraccionService, times(1)).invalidarCacheCatalogo();
    }

    @Test
    @DisplayName("procesarCompraOnline - Rechaza tarifa de tiempo que pertenece a otra atracción o está inactiva (P0 fraude)")
    void procesarCompraOnline_TarifaDeOtraAtraccionOInactiva_LanzaExcepcion() {
        Atraccion otraAtraccion = Atraccion.builder().id(99L).nombre("Otra").estado(EstadoAtraccion.ACTIVO).build();
        TarifaTiempo tarifaAjena = TarifaTiempo.builder()
                .id(200L)
                .atraccion(otraAtraccion)
                .duracionMinutos(5)
                .precio(BigDecimal.valueOf(1000))
                .activo(true)
                .build();

        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 200L, null, "Lucas", 6, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas"))
                .thenReturn(Optional.of(Menor.builder().id(20L).nombreCompleto("Lucas").edad(6).cliente(clienteExistente).build()));
        when(tarifaTiempoRepository.findById(200L)).thenReturn(Optional.of(tarifaAjena));

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(req));
        assertTrue(ex.getMessage().contains("no pertenece a la atracción"));
        verifyNoInteractions(ventaRepository);
    }

    @Test
    @DisplayName("procesarCompraOnline - Rechaza método de pago presencial EFECTIVO en canal online")
    void procesarCompraOnline_MetodoPagoEfectivo_LanzaExcepcion() {
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.EFECTIVO, List.of(item), null
        );

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(req));
        assertTrue(ex.getMessage().contains("no está habilitado para compras online"));
        verifyNoInteractions(ventaRepository);
    }

    @Test
    @DisplayName("obtenerCatalogoPublico - Calcula ocupacionActual, cuposLibres y horaProximoIngreso para atracción llena")
    void obtenerCatalogoPublico_AtraccionLlena_IncluyeHoraEstimada() {
        atraccionActiva.setCapacidadMaxima(2);
        LocalDateTime horaEstimada = LocalDateTime.of(2026, 11, 20, 16, 20);

        when(atraccionRepository.findByEstadoInOrderByNombreAsc(List.of(EstadoAtraccion.ACTIVO)))
                .thenReturn(List.of(atraccionActiva));
        when(tarifaTiempoRepository.findByAtraccionIdInAndActivoTrueOrderByDuracionMinutosAsc(List.of(1L)))
                .thenReturn(List.of(tarifaTiempo));
        when(tarifaEventoRepository.findByAtraccionIdInAndActivoTrueOrderByIntentosAsc(List.of(1L)))
                .thenReturn(List.of());
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(sesionJuegoRepository.countActivasPorAtraccionIds(eq(List.of(1L)), any()))
                .thenReturn(List.<Object[]>of(new Object[]{1L, 2L}));
        when(estimadorIngresoService.estimarProximoIngresoBatch(any(), any(), any()))
                .thenReturn(java.util.Map.of(1L, horaEstimada));

        List<CatalogoAtraccionOnlineDTO> catalogo = tiendaService.obtenerCatalogoPublico();

        assertEquals(1, catalogo.size());
        assertEquals(2, catalogo.get(0).ocupacionActual());
        assertEquals(0, catalogo.get(0).cuposLibres());
        assertEquals(horaEstimada, catalogo.get(0).horaProximoIngreso());
        assertEquals("16:20 (aprox.)", catalogo.get(0).ingresoTexto());
    }

    @Test
    @DisplayName("procesarCompraOnline - Persiste horas estimadas escalonadas en Ticket y las envía al correo con totales")
    void procesarCompraOnline_ConAforoLleno_AsignaHorasEscalonadas() {
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 2);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );

        LocalDateTime h1 = LocalDateTime.of(2026, 11, 20, 15, 10);
        LocalDateTime h2 = LocalDateTime.of(2026, 11, 20, 15, 25);

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas"))
                .thenReturn(Optional.of(Menor.builder().id(20L).nombreCompleto("Lucas").edad(6).cliente(clienteExistente).build()));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(99L);
            return v;
        });
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(estimadorIngresoService.estimar(eq(atraccionActiva), eq(List.of(15, 15)), any()))
                .thenReturn(List.of(h1, h2));

        List<Ticket> guardados = new java.util.ArrayList<>();
        when(ticketRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<Ticket> lote = inv.getArgument(0);
            guardados.addAll(lote);
            return lote;
        });

        CompraOnlineResponseDTO response = tiendaService.procesarCompraOnline(req);

        assertEquals(2, guardados.size());
        assertEquals(h1, guardados.get(0).getHoraIngresoEstimada());
        assertEquals(h2, guardados.get(1).getHoraIngresoEstimada());
        assertEquals("15:10 (aprox.)", response.tickets().get(0).ingresoTexto());
        assertEquals("15:25 (aprox.)", response.tickets().get(1).ingresoTexto());

        verify(emailService).enviarBoletasCompraOnline(
                eq("carlos@gmail.com"),
                eq("Carlos Mendoza"),
                any(),
                eq(BigDecimal.valueOf(30000).setScale(2)),
                eq(BigDecimal.ZERO.setScale(2)),
                eq(BigDecimal.valueOf(30000).setScale(2)),
                eq(MetodoPago.NEQUI),
                eq(response.tickets())
        );
    }

    @Test
    @DisplayName("consultarBoletosActivos - Exige segundo factor (correo o código de orden) y resuelve modalidad real")
    void consultarBoletosActivos_IncluyeHoraIngresoEstimada() {
        assertThrows(ReglaNegocioException.class,
                () -> tiendaService.consultarBoletosActivos("1098765432", null, null));

        LocalDateTime horaEstimada = LocalDateTime.of(2026, 11, 20, 17, 45);
        Ticket ticket = Ticket.builder()
                .uuidCodigo(UUID.randomUUID())
                .detalleVenta(DetalleVenta.builder()
                        .atraccion(atraccionActiva)
                        .tipoTarifa(TipoTarifa.TIEMPO)
                        .tarifaTiempoId(100L)
                        .precioUnitario(BigDecimal.valueOf(15000))
                        .build())
                .menor(Menor.builder().nombreCompleto("Sofía").edad(5).build())
                .estadoTicket(EstadoTicket.PAGADO)
                .fechaEmision(LocalDateTime.now())
                .horaIngresoEstimada(horaEstimada)
                .build();

        when(ticketRepository.buscarBoletosActivosPorDocumentoYCorreo(
                eq("1098765432"), eq("carlos@gmail.com"), any(), any()))
                .thenReturn(List.of(ticket));
        when(tarifaTiempoRepository.findAllById(any())).thenReturn(List.of(tarifaTiempo));

        List<com.software.territoriodeninos.dto.tienda.TicketOnlineDTO> res =
                tiendaService.consultarBoletosActivos("1098765432", "carlos@gmail.com", null);

        assertEquals(1, res.size());
        assertEquals("15 min", res.get(0).modalidadTexto());
        assertEquals(horaEstimada, res.get(0).horaIngresoEstimada());
        assertEquals("17:45 (aprox.)", res.get(0).ingresoTexto());
    }

    @Test
    @DisplayName("procesarCompraOnline - Desglosa IVA incluido del 19% sin sumar impuesto extra encima del precio publicado")
    void procesarCompraOnline_ConIva19_AplicaIvaIncluido() {
        ConfiguracionParque configIva = ConfiguracionParque.builder()
                .aplicaImpuesto(true)
                .porcentajeImpuesto(new BigDecimal("19.00"))
                .build();
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 2);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(configuracionParqueRepository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(configIva));
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas"))
                .thenReturn(Optional.of(Menor.builder().id(20L).nombreCompleto("Lucas").edad(6).cliente(clienteExistente).build()));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(88L);
            return v;
        });
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ticketRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        CompraOnlineResponseDTO res = tiendaService.procesarCompraOnline(req);

        assertEquals(new BigDecimal("25210.08"), res.subtotal());
        assertEquals(new BigDecimal("4789.92"), res.impuestos());
        assertEquals(new BigDecimal("30000.00"), res.total());
    }

    @Test
    @DisplayName("procesarCompraOnline - Idempotency-Key devuelve la orden existente y rechaza colisión entre clientes")
    void procesarCompraOnline_ConIdempotencyKey_NoDuplica() {
        String keyValida = "idem-compra-test-0001";
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );
        String fingerprint = IdempotencyUtil.calcularFingerprint(
                "1098765432", "carlos@gmail.com", "NEQUI", "1|100|null|lucas|6|1"
        );
        Venta existente = Venta.builder()
                .id(77L)
                .cliente(clienteExistente)
                .codigoOrden("ORD-IDEM-777")
                .idempotencyKey(keyValida)
                .idempotencyFingerprint(fingerprint)
                .subtotal(BigDecimal.valueOf(15000))
                .impuestos(BigDecimal.ZERO)
                .montoTotal(BigDecimal.valueOf(15000))
                .metodoPago(MetodoPago.NEQUI)
                .estadoVenta(EstadoVenta.PAGADO)
                .fechaVenta(LocalDateTime.now())
                .build();
        when(ventaRepository.findByIdempotencyKey(keyValida)).thenReturn(Optional.of(existente));
        when(ticketRepository.findByDetalleVentaVentaIdOrderByFechaEmisionAsc(77L)).thenReturn(List.of());

        CompraOnlineResponseDTO res = tiendaService.procesarCompraOnline(req, keyValida);

        assertEquals("ORD-IDEM-777", res.codigoOrden());
        verify(ventaRepository, never()).save(any());
        verifyNoInteractions(emailService);

        CompraOnlineRequestDTO reqAtacante = new CompraOnlineRequestDTO(
                "9999999999", "Otro", "Cliente", "3109999999",
                "otro@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );
        assertThrows(ConflictoException.class, () -> tiendaService.procesarCompraOnline(reqAtacante, keyValida));
        assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(req, "idem-abc"));
    }

    @Test
    @DisplayName("procesarCompraOnline - Protege PII y no asocia menor si el correo no coincide con cliente existente")
    void procesarCompraOnline_CorreoNoCoincide_NoExponeNombreNiAsociaMenor() {
        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Sofía", 6, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Atacante", "Externo", "3000000000",
                "otro@correo.com", MetodoPago.NEQUI, List.of(item), null
        );

        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(91L);
            return v;
        });
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ticketRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        CompraOnlineResponseDTO res = tiendaService.procesarCompraOnline(req);

        assertEquals("Atacante Externo", res.clienteNombreCompleto());
        verifyNoInteractions(menorRepository);
    }

    @Test
    @DisplayName("procesarCompraOnline + confirmarPagoWebhook - Flujo 2 fases con firma HMAC válida e inválida")
    void procesarCompraOnline_DosFasesYWebhookHmac() throws Exception {
        tiendaService.setPagoSimuladoHabilitado(false);
        String secret = "super-secret-webhook-key-32bytes!";
        tiendaService.setWebhookSecret(secret);

        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Lucas", 6, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(item), null
        );
        Menor menorMock = Menor.builder().id(20L).nombreCompleto("Lucas").edad(6).cliente(clienteExistente).build();
        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas")).thenReturn(Optional.of(menorMock));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(501L);
            return v;
        });
        DetalleVenta dvGuardado = DetalleVenta.builder()
                .id(601L).atraccion(atraccionActiva).menor(menorMock)
                .tipoTarifa(TipoTarifa.TIEMPO).tarifaTiempoId(100L)
                .precioUnitario(BigDecimal.valueOf(15000)).cantidad(1)
                .build();
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenReturn(dvGuardado);

        CompraOnlineResponseDTO ordenPendiente = tiendaService.procesarCompraOnline(req);
        assertTrue(ordenPendiente.tickets().isEmpty());
        assertEquals(EstadoVenta.PENDIENTE, ordenPendiente.estadoVenta());
        verify(ticketRepository, never()).save(any());
        verify(ticketRepository, never()).saveAll(any());
        verifyNoInteractions(emailService);

        String payload = "{\"codigoOrden\":\"" + ordenPendiente.codigoOrden() + "\",\"estado\":\"APROBADO\"}";
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> tiendaService.confirmarPagoWebhook(payload, "firma-invalida"));

        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02x", b));

        Venta ventaPendiente = Venta.builder()
                .id(501L).cliente(clienteExistente).codigoOrden(ordenPendiente.codigoOrden())
                .subtotal(BigDecimal.valueOf(15000)).impuestos(BigDecimal.ZERO).montoTotal(BigDecimal.valueOf(15000))
                .metodoPago(MetodoPago.NEQUI).estadoVenta(EstadoVenta.PENDIENTE).congelada(false)
                .detalles(List.of(dvGuardado))
                .build();
        when(ventaRepository.findByCodigoOrden(ordenPendiente.codigoOrden())).thenReturn(Optional.of(ventaPendiente));
        when(ventaRepository.confirmarPagoPendiente(501L)).thenReturn(1);
        when(ticketRepository.findByDetalleVentaVentaIdOrderByFechaEmisionAsc(501L)).thenReturn(List.of());
        when(ticketRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        WebhookPagoTiendaResponseDTO confirmada = tiendaService.confirmarPagoWebhook(payload, hex.toString());
        assertEquals(1, confirmada.cantidadTicketsEmitidos());
        assertEquals(EstadoVenta.PAGADO, confirmada.estadoVenta());
        assertTrue(confirmada.procesado());
        verify(emailService, times(1)).enviarBoletasCompraOnline(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("procesarCompraOnline - Unifica MINUTO_BASE (tarifaMinuto * duracionBase) y rechaza EVENTOS_CAIDAS")
    void procesarCompraOnline_MinutoBaseUnificadoYRechazaEventosCaidas() {
        Atraccion toro = Atraccion.builder()
                .id(2L).nombre("Toro").tipo(TipoAtraccion.EVENTOS_CAIDAS).estado(EstadoAtraccion.ACTIVO)
                .edadMinima(5).edadMaxima(15).tarifaMinuto(BigDecimal.valueOf(500)).duracionMinutosBase(5)
                .build();
        ItemCompraOnlineDTO itemToro = new ItemCompraOnlineDTO(2L, null, null, "Lucas", 8, 1);
        CompraOnlineRequestDTO reqToro = new CompraOnlineRequestDTO(
                "1098765432", "Carlos", "Mendoza", "3101234567",
                "carlos@gmail.com", MetodoPago.NEQUI, List.of(itemToro), null
        );
        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(atraccionRepository.findById(2L)).thenReturn(Optional.of(toro));
        when(menorRepository.findByClienteIdAndNombreCompletoIgnoreCase(10L, "Lucas"))
                .thenReturn(Optional.of(Menor.builder().id(20L).nombreCompleto("Lucas").edad(8).cliente(clienteExistente).build()));

        assertThrows(ReglaNegocioException.class, () -> tiendaService.procesarCompraOnline(reqToro));
    }

    @Test
    @DisplayName("confirmarPagoWebhook - Rechaza monto discrepante (409) y timestamp fuera de ventana (403); conserva snapshot en PENDIENTE")
    void confirmarPagoWebhook_ValidaMontoReplayYSnapshot() throws Exception {
        tiendaService.setPagoSimuladoHabilitado(false);
        String secret = "super-secret-webhook-key-32bytes!";
        tiendaService.setWebhookSecret(secret);

        ItemCompraOnlineDTO item = new ItemCompraOnlineDTO(1L, 100L, null, "Camila", 7, 1);
        CompraOnlineRequestDTO req = new CompraOnlineRequestDTO(
                "1098765432", "Otro", "Nombre", "3101234567",
                "otro@correo.com", MetodoPago.NEQUI, List.of(item), null
        );
        when(clienteRepository.findByNumeroDocumento("1098765432")).thenReturn(Optional.of(clienteExistente));
        when(atraccionRepository.findById(1L)).thenReturn(Optional.of(atraccionActiva));
        when(tarifaTiempoRepository.findById(100L)).thenReturn(Optional.of(tarifaTiempo));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(inv -> {
            Venta v = inv.getArgument(0);
            v.setId(502L);
            return v;
        });
        when(detalleVentaRepository.save(any(DetalleVenta.class))).thenAnswer(inv -> inv.getArgument(0));

        tiendaService.procesarCompraOnline(req);
        verify(ventaRepository).save(argThat(v ->
                EstadoVenta.PENDIENTE.equals(v.getEstadoVenta())
                        && v.getMontoRecibido() != null
                        && v.getMontoRecibido().compareTo(BigDecimal.ZERO) == 0
        ));
        verify(detalleVentaRepository).save(argThat(d ->
                "Camila".equals(d.getMenorNombreSnapshot()) && Integer.valueOf(7).equals(d.getMenorEdadSnapshot())
        ));

        String payloadMontoMal = "{\"codigoOrden\":\"ORD-W1\",\"estado\":\"APROBADO\",\"monto\":1000}";
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(payloadMontoMal.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02x", b));

        Venta ventaPendiente = Venta.builder()
                .id(502L).cliente(clienteExistente).codigoOrden("ORD-W1")
                .montoTotal(BigDecimal.valueOf(15000)).estadoVenta(EstadoVenta.PENDIENTE).congelada(false)
                .build();
        when(ventaRepository.findByCodigoOrden("ORD-W1")).thenReturn(Optional.of(ventaPendiente));

        assertThrows(ConflictoException.class,
                () -> tiendaService.confirmarPagoWebhook(payloadMontoMal, hex.toString()));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> tiendaService.confirmarPagoWebhook(payloadMontoMal, hex.toString(), "1000"));
    }
}
