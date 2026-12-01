package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.*;
import com.software.territoriodeninos.entity.*;
import com.software.territoriodeninos.exception.*;
import com.software.territoriodeninos.repository.*;
import com.software.territoriodeninos.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("OperacionServiceImplTest - Pruebas del servicio de operación, asignación de estación y validación QR (HU-24 a HU-26, HU-34)")
class OperacionServiceImplTest {

    @Mock
    private AsignacionOperarioRepository asignacionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private AtraccionRepository atraccionRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private SesionJuegoRepository sesionJuegoRepository;
    @Mock
    private DetalleVentaRepository detalleVentaRepository;
    @Mock
    private LogEscaneoQrRepository logEscaneoQrRepository;
    @Mock
    private LogIncidentePausaRepository logIncidentePausaRepository;
    @Mock
    private TarifaTiempoRepository tarifaTiempoRepository;
    @Mock
    private TarifaEventoRepository tarifaEventoRepository;
    @Mock
    private OperacionWebSocketPublisher webSocketPublisher;
    @Mock
    private AuditoriaOperacionService auditoriaOperacionService;
    @Mock
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Mock
    private Authentication authentication;

    @InjectMocks
    private OperacionServiceImpl operacionService;

    private Usuario operario;
    private Usuario admin;
    private Rol rolOperario;
    private Rol rolAdmin;
    private Atraccion atraccion;
    private Atraccion otraAtraccion;
    private AsignacionOperario asignacion;
    private Cliente cliente;
    private Menor menor;
    private Venta venta;
    private DetalleVenta detalleVenta;
    private Ticket ticket;
    private UUID ticketUuid;

    @BeforeEach
    void setUp() {
        ticketUuid = UUID.randomUUID();

        rolOperario = Rol.builder()
                .id(2L)
                .nombre(NombreRol.OPERARIO)
                .build();

        rolAdmin = Rol.builder()
                .id(1L)
                .nombre(NombreRol.ADMINISTRADOR)
                .build();

        operario = Usuario.builder()
                .id(5L)
                .nombre("Carlos Operario")
                .correo("carlos@territoriodeninos.com")
                .rol(rolOperario)
                .estado(EstadoUsuario.ACTIVO)
                .build();

        admin = Usuario.builder()
                .id(1L)
                .nombre("Admin General")
                .correo("admin@territoriodeninos.com")
                .rol(rolAdmin)
                .estado(EstadoUsuario.ACTIVO)
                .build();

        atraccion = Atraccion.builder()
                .id(10L)
                .nombre("Piscina de Pelotas")
                .descripcion("Atracción acuática de pelotas")
                .tipo(TipoAtraccion.TEMPORIZADA)
                .capacidadMaxima(20)
                .duracionMinutosBase(15)
                .toleranciaMinutos(5)
                .caidasLimite(3)
                .edadMinima(3)
                .edadMaxima(10)
                .estado(EstadoAtraccion.ACTIVO)
                .build();

        otraAtraccion = Atraccion.builder()
                .id(20L)
                .nombre("Toro Mecánico")
                .descripcion("Atracción por evento")
                .tipo(TipoAtraccion.EVENTOS_CAIDAS)
                .capacidadMaxima(5)
                .duracionMinutosBase(5)
                .toleranciaMinutos(2)
                .caidasLimite(3)
                .edadMinima(6)
                .edadMaxima(14)
                .estado(EstadoAtraccion.ACTIVO)
                .build();

        asignacion = AsignacionOperario.builder()
                .id(100L)
                .usuario(operario)
                .atraccion(atraccion)
                .fechaAsignacion(LocalDate.now())
                .horaInicio(LocalDateTime.now().minusHours(2))
                .estado(EstadoAsignacion.ACTIVA)
                .build();

        cliente = Cliente.builder()
                .id(1L)
                .numeroDocumento("1094988776")
                .nombres("Valentina")
                .apellidos("Restrepo")
                .telefono("3127894561")
                .correo("valen@mail.com")
                .build();

        menor = Menor.builder()
                .id(15L)
                .numeroDocumento("1234567890")
                .nombreCompleto("Sofia Restrepo")
                .edad(5)
                .fechaNacimiento(LocalDate.now().minusYears(5))
                .cliente(cliente)
                .build();

        venta = Venta.builder()
                .id(50L)
                .cliente(cliente)
                .montoTotal(new BigDecimal("30000.00"))
                .metodoPago(MetodoPago.EFECTIVO)
                .estadoVenta(EstadoVenta.PAGADO)
                .build();

        detalleVenta = DetalleVenta.builder()
                .id(200L)
                .venta(venta)
                .atraccion(atraccion)
                .menor(menor)
                .tipoTarifa(TipoTarifa.TIEMPO)
                .tarifaTiempoId(1L)
                .subtotal(new BigDecimal("30000.00"))
                .build();

        ticket = Ticket.builder()
                .uuidCodigo(ticketUuid)
                .detalleVenta(detalleVenta)
                .menor(menor)
                .estadoTicket(EstadoTicket.PAGADO)
                .fechaEmision(LocalDateTime.now().minusMinutes(15))
                .build();
    }

    // =========================================================
    // Pruebas HU-24.01 a HU-24.03: Obtener Estación Activa
    // =========================================================

    @Test
    @DisplayName("obtenerEstacionActiva - Retorna DTO con aforo y datos completos cuando operario tiene turno activo")
    void obtenerEstacionActiva_exito() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any()))
                .thenReturn(6);

        EstacionTrabajoDTO dto = operacionService.obtenerEstacionActiva(authentication);

        assertNotNull(dto);
        assertEquals(100L, dto.asignacionId());
        assertEquals("Carlos Operario", dto.operarioNombre());
        assertEquals(10L, dto.atraccionId());
        assertEquals("Piscina de Pelotas", dto.atraccionNombre());
        assertEquals(20, dto.capacidadMaxima());
        assertEquals(6, dto.aforoActual());
        assertEquals(14, dto.cuposDisponibles());
        assertEquals("3 a 10 años", dto.rangoEdad());
    }

    @Test
    @DisplayName("obtenerEstacionActiva - Lanza AccessDeniedException si el usuario no está autenticado (fail-closed)")
    void obtenerEstacionActiva_usuarioNoAutenticado_lanzaExcepcion() {
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> operacionService.obtenerEstacionActiva(null));
    }

    @Test
    @DisplayName("obtenerEstacionActiva - Lanza RecursoNoEncontradoException si no tiene estación asignada activa")
    void obtenerEstacionActiva_sinAsignacion_lanza404() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.empty());
        when(asignacionRepository.findByUsuarioIdAndEstado(eq(5L), eq(EstadoAsignacion.ACTIVA)))
                .thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class, () -> operacionService.obtenerEstacionActiva(authentication));
    }

    @Test
    @DisplayName("vincularEstacion - Vincula correctamente al operario cuando la atracción está libre")
    void vincularEstacion_exito() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findByAtraccionIdAndEstado(10L, EstadoAsignacion.ACTIVA)).thenReturn(List.of());
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.empty(), Optional.of(asignacion));
        when(asignacionRepository.findByUsuarioIdAndEstado(eq(5L), eq(EstadoAsignacion.ACTIVA)))
                .thenReturn(Optional.empty());

        EstacionTrabajoDTO dto = operacionService.vincularEstacion(10L, authentication);

        assertNotNull(dto);
        assertEquals(10L, dto.atraccionId());
        verify(asignacionRepository, times(1)).save(any(AsignacionOperario.class));
    }

    @Test
    @DisplayName("vincularEstacion - Lanza ConflictoException si la atracción ya está ocupada por otro operario")
    void vincularEstacion_ocupadaPorOtro_lanzaConflicto() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));

        Usuario otroOperario = Usuario.builder()
                .id(99L)
                .nombre("Otro Operario")
                .correo("otro@territoriodeninos.com")
                .build();
        AsignacionOperario asignacionOtro = AsignacionOperario.builder()
                .id(200L)
                .usuario(otroOperario)
                .atraccion(atraccion)
                .estado(EstadoAsignacion.ACTIVA)
                .build();

        when(asignacionRepository.findByAtraccionIdAndEstado(10L, EstadoAsignacion.ACTIVA)).thenReturn(List.of(asignacionOtro));

        assertThrows(com.software.territoriodeninos.exception.ConflictoException.class,
                () -> operacionService.vincularEstacion(10L, authentication));
        verify(asignacionRepository, never()).save(any(AsignacionOperario.class));
    }

    @Test
    @DisplayName("desvincularEstacion - Finaliza la asignación activa del operario")
    void desvincularEstacion_exito() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        operacionService.desvincularEstacion(authentication);

        assertEquals(EstadoAsignacion.FINALIZADA, asignacion.getEstado());
        verify(asignacionRepository, times(1)).save(asignacion);
    }

    // =========================================================
    // Pruebas HU-24.04: Intercepción de Estación No Asignada
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Lanza EstacionNoAutorizadaException (403) si el operario escanea otra atracción (HU-24.04)")
    void escanearTicket_operarioOtraEstacion_lanza403() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        // Intenta escanear para "otraAtraccion" (ID 20), pero su asignación es para "atraccion" (ID 10)
        when(atraccionRepository.findById(20L)).thenReturn(Optional.of(otraAtraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 20L, LocalDateTime.now());

        assertThrows(EstacionNoAutorizadaException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );
    }

    // =========================================================
    // Pruebas HU-34.01 y HU-34.02: Control de Aforo Máximo
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Lanza AforoCompletoException (409) si la atracción está al 100% de aforo")
    void escanearTicket_aforoLleno_lanza409() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        // Capacidad es 20, simulamos 20 sesiones activas
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any()))
                .thenReturn(20);

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        assertThrows(AforoCompletoException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        // Verifica auditoría de log de rechazo
        verify(logEscaneoQrRepository, atLeastOnce()).save(any(LogEscaneoQr.class));
    }

    // =========================================================
    // Pruebas HU-26.03: Validación Algorítmica de Estado del Ticket
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Lanza RecursoNoEncontradoException (404) si el ticket UUID no existe")
    void escanearTicket_ticketNoEncontrado_lanza404() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.empty());

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        assertThrows(RecursoNoEncontradoException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        verify(logEscaneoQrRepository, atLeastOnce()).save(any(LogEscaneoQr.class));
    }

    @Test
    @DisplayName("escanearTicket - Lanza TicketInvalidoOperacionException con CONFLICT (409) si el ticket está CONSUMIDO")
    void escanearTicket_ticketConsumido_lanza409() {
        ticket.setEstadoTicket(EstadoTicket.CONSUMIDO);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        TicketInvalidoOperacionException ex = assertThrows(TicketInvalidoOperacionException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verify(logEscaneoQrRepository, atLeastOnce()).save(any(LogEscaneoQr.class));
    }

    // =========================================================
    // Pruebas HU-26.04: Coincidencia Estricta de Atracción
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Lanza TicketInvalidoOperacionException con 422 si el ticket es de otra atracción (HU-26.04)")
    void escanearTicket_atraccionDistinta_lanza422() {
        // Ticket fue comprado para otra atracción
        detalleVenta.setAtraccion(otraAtraccion);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        TicketInvalidoOperacionException ex = assertThrows(TicketInvalidoOperacionException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertTrue(ex.getMessage().contains("Toro Mecánico"));
    }

    // =========================================================
    // Pruebas HU-26.05: Rango de Edad del Menor
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Lanza TicketInvalidoOperacionException con 422 si el menor es menor que edadMinima")
    void escanearTicket_menorMenorDeEdadMinima_lanza422() {
        // Atracción requiere mínimo 3 años, menor tiene 2 años
        menor.setEdad(2);
        menor.setFechaNacimiento(LocalDate.now().minusYears(2));

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        TicketInvalidoOperacionException ex = assertThrows(TicketInvalidoOperacionException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertTrue(ex.getMessage().contains("edad mínima requerida"));
    }

    @Test
    @DisplayName("escanearTicket - Lanza TicketInvalidoOperacionException con 422 si el menor supera edadMaxima")
    void escanearTicket_menorMayorDeEdadMaxima_lanza422() {
        // Atracción permite máximo 10 años, menor tiene 12 años
        menor.setEdad(12);
        menor.setFechaNacimiento(LocalDate.now().minusYears(12));

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        TicketInvalidoOperacionException ex = assertThrows(TicketInvalidoOperacionException.class, () ->
                operacionService.escanearTicket(request, authentication, "192.168.1.100")
        );

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        assertTrue(ex.getMessage().contains("supera la edad máxima permitida"));
    }

    // =========================================================
    // Pruebas Éxito Validación y Auditoría Log (HU-25.03, HU-26.02)
    // =========================================================

    @Test
    @DisplayName("escanearTicket - Éxito con tarifa de tiempo retorna DTO y registra log en BD (HU-25.03)")
    void escanearTicket_exito_registraLog() {
        TarifaTiempo tarifaTiempo = TarifaTiempo.builder()
                .id(1L)
                .duracionMinutos(30)
                .precio(new BigDecimal("30000.00"))
                .build();

        when(tarifaTiempoRepository.findById(1L)).thenReturn(Optional.of(tarifaTiempo));

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(3);

        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        ValidacionTicketResponseDTO response = operacionService.escanearTicket(request, authentication, "192.168.1.100");

        assertNotNull(response);
        assertTrue(response.valido());
        assertEquals(ticketUuid, response.uuidTicket());
        assertEquals("Piscina de Pelotas", response.atraccionNombre());
        assertEquals("Sofia Restrepo", response.menorNombre());
        assertEquals(5, response.menorEdad());
        assertEquals("Valentina Restrepo", response.acudienteNombre());
        assertEquals(30, response.minutosAutorizados());

        verify(logEscaneoQrRepository).save(argThat(log ->
                ticketUuid.equals(log.getUuidLeido()) &&
                        "VALIDADO_EXITOSO".equals(log.getResultado()) &&
                        "192.168.1.100".equals(log.getDireccionIp())
        ));
    }

    @Test
    @DisplayName("escanearTicket - Éxito resolviendo ticket por prefijo o código de boleta corto (HU-25.01)")
    void escanearTicket_conCodigoPrefijo_exito() {
        TarifaTiempo tarifaTiempo = TarifaTiempo.builder()
                .id(1L)
                .duracionMinutos(30)
                .precio(new BigDecimal("30000.00"))
                .build();

        when(tarifaTiempoRepository.findById(1L)).thenReturn(Optional.of(tarifaTiempo));

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(3);

        when(ticketRepository.findByUuidCodigoStartingWith(eq("a53d6012"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(ticket));

        EscaneoQrRequestDTO request = new EscaneoQrRequestDTO("BOL-A53D6012", 10L, LocalDateTime.now());

        ValidacionTicketResponseDTO response = operacionService.escanearTicket(request, authentication, "192.168.1.100");

        assertNotNull(response);
        assertTrue(response.valido());
        assertEquals(ticketUuid, response.uuidTicket());
        assertEquals("Piscina de Pelotas", response.atraccionNombre());
    }

    // =========================================================
    // Pruebas HU-34.03: Consulta de Aforo Actual
    // =========================================================

    @Test
    @DisplayName("obtenerAforoActual - Calcula cupos y porcentaje de aforo correctamente (HU-34.03)")
    void obtenerAforoActual_calculaMetricasCorrectamente() {
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(14);

        AforoActualDTO dto = operacionService.obtenerAforoActual(10L);

        assertNotNull(dto);
        assertEquals(10L, dto.atraccionId());
        assertEquals(20, dto.capacidadMaxima());
        assertEquals(14, dto.ocupacionActiva());
        assertEquals(6, dto.cuposLibres());
        assertEquals(70.0, dto.porcentajeOcupacion());
        assertFalse(dto.aforoCompleto());
    }

    @Test
    @DisplayName("obtenerAforoActual - Lanza RecursoNoEncontradoException si atracción no existe")
    void obtenerAforoActual_atraccionNoExiste_lanza404() {
        when(atraccionRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class, () -> operacionService.obtenerAforoActual(999L));
    }

    // =========================================================
    // Pruebas Fase 2: Inicio, Cola Activa, Pausas y Reanudación
    // =========================================================

    @Test
    @DisplayName("iniciarSesion - Cambia ticket a EN_USO, guarda sesión, calcula horaFin y publica por WebSocket (HU-27.05)")
    void iniciarSesion_exito() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(4);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        when(sesionJuegoRepository.save(any(SesionJuego.class))).thenAnswer(invocation -> {
            SesionJuego s = invocation.getArgument(0);
            s.setId(500L);
            return s;
        });

        InicioSesionRequestDTO request = new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        SesionJuegoResponseDTO response = operacionService.iniciarSesion(request, authentication);

        assertNotNull(response);
        assertEquals(500L, response.sesionId());
        assertEquals("Piscina de Pelotas", response.atraccionNombre());
        assertEquals("Sofia Restrepo", response.menorNombre());
        assertEquals("EN_CURSO", response.estadoSesion());
        assertEquals(ticketUuid, response.ticketUuid());

        assertEquals(EstadoTicket.EN_USO, ticket.getEstadoTicket());
        verify(ticketRepository).save(ticket);
        verify(sesionJuegoRepository).save(any(SesionJuego.class));
        verify(webSocketPublisher).publicarNuevoIngreso(eq(10L), any(SesionJuegoResponseDTO.class), any(ColaAtraccionResponseDTO.class));
    }

    @Test
    @DisplayName("iniciarSesion - Lanza AforoCompletoException (409) si la atracción está al 100% de aforo")
    void iniciarSesion_aforoLleno_lanza409() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(20);

        InicioSesionRequestDTO request = new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        assertThrows(AforoCompletoException.class, () -> operacionService.iniciarSesion(request, authentication));
    }

    @Test
    @DisplayName("iniciarSesion - Lanza TicketInvalidoOperacionException con CONFLICT (409) si el ticket no está en PAGADO")
    void iniciarSesion_ticketNoPagado_lanza409() {
        ticket.setEstadoTicket(EstadoTicket.CONSUMIDO);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        InicioSesionRequestDTO request = new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        assertThrows(TicketInvalidoOperacionException.class, () -> operacionService.iniciarSesion(request, authentication));
    }

    @Test
    @DisplayName("iniciarSesion - Lanza TicketInvalidoOperacionException con 422 si el ticket es de otra atracción")
    void iniciarSesion_atraccionDistinta_lanza422() {
        detalleVenta.setAtraccion(otraAtraccion);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(5);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));

        InicioSesionRequestDTO request = new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        assertThrows(TicketInvalidoOperacionException.class, () -> operacionService.iniciarSesion(request, authentication));
    }

    @Test
    @DisplayName("obtenerCola - Retorna cola con sesiones ordenadas y métricas consolidadas (HU-28.02)")
    void obtenerCola_exito() {
        SesionJuego sesionActiva = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(LocalDateTime.now().minusMinutes(5))
                .horaFin(LocalDateTime.now().plusMinutes(10))
                .duracionSegundos(900)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(sesionJuegoRepository.findByAtraccionIdAndEstadoSesionIn(eq(10L), any()))
                .thenReturn(List.of(sesionActiva));

        ColaAtraccionResponseDTO cola = operacionService.obtenerCola(10L, authentication);

        assertNotNull(cola);
        assertEquals(10L, cola.atraccionId());
        assertEquals("Piscina de Pelotas", cola.atraccionNombre());
        assertEquals(20, cola.capacidadMaxima());
        assertEquals(1, cola.ocupacionActiva());
        assertEquals(19, cola.cuposDisponibles());
        assertEquals(1, cola.sesionesActivas().size());
        assertEquals(100L, cola.sesionesActivas().get(0).sesionId());
    }

    @Test
    @DisplayName("pausarSesion - Congela tiempo restante, cambia estado a PAUSADA y persiste incidente de auditoría (HU-29.03)")
    void pausarSesion_exito() {
        LocalDateTime now = LocalDateTime.now();
        SesionJuego sesionEnCurso = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(now.minusMinutes(5))
                .horaFin(now.plusSeconds(600))
                .duracionSegundos(900)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionEnCurso));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        PausaRequestDTO request = new PausaRequestDTO("Menor requiere ir al baño");

        SesionJuegoResponseDTO response = operacionService.pausarSesion(100L, request, authentication);

        assertNotNull(response);
        assertEquals("PAUSADA", response.estadoSesion());
        assertNotNull(response.tiempoRestantePausa());
        assertTrue(response.tiempoRestantePausa() > 0);

        assertEquals(EstadoSesionJuego.PAUSADA, sesionEnCurso.getEstadoSesion());
        verify(sesionJuegoRepository).save(sesionEnCurso);
        verify(logIncidentePausaRepository).save(any(LogIncidentePausa.class));
        verify(webSocketPublisher).publicarPausa(eq(10L), eq(100L), eq("Menor requiere ir al baño"), any(), any());
    }

    @Test
    @DisplayName("pausarSesion - Lanza ReglaNegocioException si la sesión no está en curso")
    void pausarSesion_sesionNoEnCurso_lanzaReglaNegocio() {
        SesionJuego sesionPausada = SesionJuego.builder()
                .id(100L)
                .atraccion(atraccion)
                .operario(operario)
                .estadoSesion(EstadoSesionJuego.PAUSADA)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionPausada));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        PausaRequestDTO request = new PausaRequestDTO("Menor requiere calzado");

        assertThrows(ReglaNegocioException.class, () -> operacionService.pausarSesion(100L, request, authentication));
    }

    @Test
    @DisplayName("reanudarSesion - Recalcula horaFin sin perder tiempo congelado y cierra auditoría de pausa (HU-29.04)")
    void reanudarSesion_exito() {
        LocalDateTime now = LocalDateTime.now();
        SesionJuego sesionPausada = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(now.minusMinutes(10))
                .horaFin(now.plusMinutes(5))
                .duracionSegundos(900)
                .tiempoRestantePausa(450)
                .fechaPausa(now.minusMinutes(2))
                .estadoSesion(EstadoSesionJuego.PAUSADA)
                .build();

        LogIncidentePausa logPausa = LogIncidentePausa.builder()
                .id(1L)
                .sesionJuego(sesionPausada)
                .operario(operario)
                .motivo("Ir al baño")
                .fechaInicioPausa(now.minusMinutes(2))
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionPausada));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(logIncidentePausaRepository.findFirstBySesionJuegoIdAndFechaFinPausaIsNullOrderByFechaInicioPausaDesc(100L))
                .thenReturn(Optional.of(logPausa));

        SesionJuegoResponseDTO response = operacionService.reanudarSesion(100L, authentication);

        assertNotNull(response);
        assertEquals("EN_CURSO", response.estadoSesion());
        assertNull(sesionPausada.getTiempoRestantePausa());
        assertNull(sesionPausada.getFechaPausa());
        assertEquals(EstadoSesionJuego.EN_CURSO, sesionPausada.getEstadoSesion());

        // Verifica que la auditoría de pausa se haya cerrado
        assertNotNull(logPausa.getFechaFinPausa());
        assertNotNull(logPausa.getDuracionSegundos());

        verify(sesionJuegoRepository).save(sesionPausada);
        verify(logIncidentePausaRepository).save(logPausa);
        verify(webSocketPublisher).publicarReanudacion(eq(10L), eq(100L), any(), any());
    }

    @Test
    @DisplayName("reanudarSesion - Lanza ReglaNegocioException si la sesión no se encuentra pausada")
    void reanudarSesion_sesionNoPausada_lanzaReglaNegocio() {
        SesionJuego sesionEnCurso = SesionJuego.builder()
                .id(100L)
                .atraccion(atraccion)
                .operario(operario)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionEnCurso));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        assertThrows(ReglaNegocioException.class, () -> operacionService.reanudarSesion(100L, authentication));
    }

    @Test
    @DisplayName("pausaGeneral - Congela todas las sesiones activas en la atracción ante contingencia general (HU-29.05)")
    void pausaGeneral_exito() {
        LocalDateTime now = LocalDateTime.now();
        SesionJuego sesion1 = SesionJuego.builder()
                .id(101L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaFin(now.plusSeconds(300))
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        SesionJuego sesion2 = SesionJuego.builder()
                .id(102L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaFin(now.plusSeconds(600))
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        when(sesionJuegoRepository.findByAtraccionIdAndEstadoSesionIn(eq(10L), eq(List.of(EstadoSesionJuego.EN_CURSO))))
                .thenReturn(List.of(sesion1, sesion2));

        PausaGeneralRequestDTO request = new PausaGeneralRequestDTO("Lluvia fuerte y tormenta eléctrica");

        ColaAtraccionResponseDTO cola = operacionService.pausaGeneral(10L, request, authentication);

        assertNotNull(cola);
        assertEquals(EstadoSesionJuego.PAUSADA, sesion1.getEstadoSesion());
        assertEquals(EstadoSesionJuego.PAUSADA, sesion2.getEstadoSesion());

        verify(sesionJuegoRepository, times(2)).save(any(SesionJuego.class));
        verify(logIncidentePausaRepository, times(2)).save(any(LogIncidentePausa.class));
        verify(webSocketPublisher).publicarPausaGeneral(eq(10L), eq("Lluvia fuerte y tormenta eléctrica"), any());
    }

    // =========================================================
    // Pruebas Fase 3: Egreso Físico, Descuento Intentos y Sincronización Epoch
    // =========================================================

    @Test
    @DisplayName("registrarSalida - Finaliza sesión, marca ticket CONSUMIDO y libera aforo por WebSocket (HU-32.02 a HU-32.05)")
    void registrarSalida_exito() {
        LocalDateTime now = LocalDateTime.now();
        ticket.setEstadoTicket(EstadoTicket.EN_USO);

        SesionJuego sesionActiva = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(now.minusMinutes(15))
                .horaFin(now)
                .duracionSegundos(900)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionActiva));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        SesionJuegoResponseDTO response = operacionService.registrarSalida(100L, authentication);

        assertNotNull(response);
        assertEquals("FINALIZADA", response.estadoSesion());
        assertEquals(EstadoSesionJuego.FINALIZADA, sesionActiva.getEstadoSesion());
        assertNotNull(sesionActiva.getFechaSalidaReal());

        // Verificación de actualización atómica del ticket a CONSUMIDO con fechaConsumo (HU-32.03)
        assertEquals(EstadoTicket.CONSUMIDO, ticket.getEstadoTicket());
        assertNotNull(ticket.getFechaConsumo());
        verify(ticketRepository).save(ticket);
        verify(sesionJuegoRepository).save(sesionActiva);

        // Verificación de emisión WebSocket de desocupación / liberación de aforo (HU-32.05)
        verify(webSocketPublisher).publicarSesionFinalizada(eq(10L), any(), any());
    }

    @Test
    @DisplayName("registrarSalida - Lanza ReglaNegocioException si la sesión ya se encuentra FINALIZADA")
    void registrarSalida_sesionYaFinalizada_lanzaReglaNegocio() {
        SesionJuego sesionFinalizada = SesionJuego.builder()
                .id(100L)
                .atraccion(atraccion)
                .operario(operario)
                .estadoSesion(EstadoSesionJuego.FINALIZADA)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionFinalizada));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        assertThrows(ReglaNegocioException.class, () -> operacionService.registrarSalida(100L, authentication));
    }

    @Test
    @DisplayName("descontarIntento - Descuenta un intento y continúa en curso si quedan intentos (HU-33.03)")
    void descontarIntento_exito_continua() {
        SesionJuego sesionToro = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(otraAtraccion)
                .menor(menor)
                .operario(admin)
                .intentosTotales(3)
                .intentosRestantes(3)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionToro));

        RegistroIntentoEventoDTO request = new RegistroIntentoEventoDTO(1, 25, "Primera ronda");

        SesionJuegoResponseDTO response = operacionService.descontarIntento(100L, request, authentication);

        assertNotNull(response);
        assertEquals(2, response.intentosRestantes());
        assertEquals(EstadoSesionJuego.EN_CURSO, sesionToro.getEstadoSesion());

        verify(sesionJuegoRepository).save(sesionToro);
        verify(webSocketPublisher).publicarColaActualizada(eq(20L), any());
    }

    @Test
    @DisplayName("descontarIntento - Finaliza automáticamente la sesión y marca ticket CONSUMIDO al llegar a 0 intentos (HU-33.04)")
    void descontarIntento_llegaACero_finalizaAutomaticamente() {
        ticket.setEstadoTicket(EstadoTicket.EN_USO);

        SesionJuego sesionUltimoIntento = SesionJuego.builder()
                .id(100L)
                .ticket(ticket)
                .atraccion(otraAtraccion)
                .menor(menor)
                .operario(admin)
                .intentosTotales(3)
                .intentosRestantes(1)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));

        when(sesionJuegoRepository.findById(100L)).thenReturn(Optional.of(sesionUltimoIntento));

        RegistroIntentoEventoDTO request = new RegistroIntentoEventoDTO(3, 18, "Tercera caída");

        SesionJuegoResponseDTO response = operacionService.descontarIntento(100L, request, authentication);

        assertNotNull(response);
        assertEquals(0, response.intentosRestantes());
        assertEquals("FINALIZADA", response.estadoSesion());
        assertEquals(EstadoSesionJuego.FINALIZADA, sesionUltimoIntento.getEstadoSesion());
        assertNotNull(sesionUltimoIntento.getFechaSalidaReal());

        assertEquals(EstadoTicket.CONSUMIDO, ticket.getEstadoTicket());
        assertNotNull(ticket.getFechaConsumo());
        verify(ticketRepository).save(ticket);
        verify(sesionJuegoRepository).save(sesionUltimoIntento);
        verify(webSocketPublisher).publicarSesionFinalizada(eq(20L), any(), any());
    }

    @Test
    @DisplayName("sincronizarReloj - Entrega epoch Unix oficial del servidor y cola recalibrada (HU-35.01, HU-35.02)")
    void sincronizarReloj_exito() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(sesionJuegoRepository.findByAtraccionIdAndEstadoSesionIn(eq(10L), any()))
                .thenReturn(List.of());

        SincronizacionRelojResponseDTO dto = operacionService.sincronizarReloj(10L, authentication);

        assertNotNull(dto);
        assertEquals(10L, dto.atraccionId());
        assertEquals("Piscina de Pelotas", dto.atraccionNombre());
        assertTrue(dto.serverEpochMillis() > 0);
        assertNotNull(dto.serverTimestamp());
        assertNotNull(dto.colaActualizada());
    }

    @Test
    @DisplayName("vincularEstacion - Reasigna operario desde otra atracción ejecutando saveAndFlush antes del insert")
    void vincularEstacion_conAsignacionPreviaEnOtraAtraccion_reasignaConSaveAndFlush() {
        AsignacionOperario asignacionPrevia = AsignacionOperario.builder()
                .id(101L)
                .usuario(operario)
                .atraccion(otraAtraccion)
                .fechaAsignacion(LocalDate.now())
                .horaInicio(LocalDateTime.now().minusHours(1))
                .estado(EstadoAsignacion.ACTIVA)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findByAtraccionIdAndEstado(10L, EstadoAsignacion.ACTIVA)).thenReturn(List.of());
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacionPrevia));
        when(asignacionRepository.save(any(AsignacionOperario.class))).thenAnswer(inv -> {
            AsignacionOperario a = inv.getArgument(0);
            a.setId(202L);
            return a;
        });

        EstacionTrabajoDTO dto = operacionService.vincularEstacion(10L, authentication);

        assertNotNull(dto);
        assertEquals(202L, dto.asignacionId());
        assertEquals(10L, dto.atraccionId());
        assertEquals(EstadoAsignacion.REASIGNADA, asignacionPrevia.getEstado());
        assertNotNull(asignacionPrevia.getHoraFin());
        verify(asignacionRepository).saveAndFlush(asignacionPrevia);
        verify(asignacionRepository).save(any(AsignacionOperario.class));
    }

    @Test
    @DisplayName("iniciarSesion - Lanza TicketInvalidoOperacionException (409) si atracción está FUERA_DE_SERVICIO")
    void iniciarSesion_atraccionFueraDeServicio_lanza409() {
        atraccion.setEstado(EstadoAtraccion.FUERA_DE_SERVICIO);

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        InicioSesionRequestDTO request = new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now());

        TicketInvalidoOperacionException ex = assertThrows(
                TicketInvalidoOperacionException.class,
                () -> operacionService.iniciarSesion(request, authentication)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verify(ticketRepository, never()).save(any());
    }

    @Test
    @DisplayName("autorizarSobreaforo - Autoriza cuando coincide con PIN configurado")
    void autorizarSobreaforo_conPinConfiguradoValido_exito() {
        operacionService.setSupervisorPin("PIN-SEG-9988");
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        AutorizarSobreaforoRequestDTO req = new AutorizarSobreaforoRequestDTO(10L, "PIN-SEG-9988", "Hermano menor");

        assertDoesNotThrow(() -> operacionService.autorizarSobreaforo(req, authentication));
    }

    @Test
    @DisplayName("autorizarSobreaforo - Sin supervisorCorreo ni PIN maestro rechaza sin barrer roles")
    void autorizarSobreaforo_conPasswordDeSupervisor_exito() {
        operacionService.setSupervisorPin("");

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        AutorizarSobreaforoRequestDTO req = new AutorizarSobreaforoRequestDTO(10L, "AdminSecret99", "Autorización gerencial");

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> operacionService.autorizarSobreaforo(req, authentication));
        verify(usuarioRepository, never()).findByRolNombre(any());
    }

    @Test
    @DisplayName("autorizarSobreaforo - Con supervisorCorreo verifica un único supervisor sin barrer roles")
    void autorizarSobreaforo_conSupervisorCorreo_verificaSoloEseSupervisor() {
        operacionService.setSupervisorPin("");
        admin.setPassword("$2a$10$hashedAdminPassword");

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(passwordEncoder.matches("AdminSecret99", "$2a$10$hashedAdminPassword")).thenReturn(true);

        AutorizarSobreaforoRequestDTO req = new AutorizarSobreaforoRequestDTO(
                10L, "AdminSecret99", "Autorización nominal", "ADMIN@territoriodeninos.com"
        );

        assertDoesNotThrow(() -> operacionService.autorizarSobreaforo(req, authentication));
        verify(usuarioRepository, never()).findByRolNombre(any());
    }

    @Test
    @DisplayName("autorizarSobreaforo - Lanza EstacionNoAutorizadaException si el operario no está asignado a esa atracción")
    void autorizarSobreaforo_operarioSinEstacionAsignada_lanzaEstacionNoAutorizada() {
        operacionService.setSupervisorPin("PIN-SEG-9988");
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.empty());
        when(asignacionRepository.findByUsuarioIdAndEstado(5L, EstadoAsignacion.ACTIVA)).thenReturn(Optional.empty());

        AutorizarSobreaforoRequestDTO req = new AutorizarSobreaforoRequestDTO(10L, "PIN-SEG-9988", "Motivo");

        assertThrows(EstacionNoAutorizadaException.class,
                () -> operacionService.autorizarSobreaforo(req, authentication));
    }

    @Test
    @DisplayName("autorizarSobreaforo - Lanza AccessDeniedException si el PIN no es válido")
    void autorizarSobreaforo_conPinInvalido_lanzaAccessDenied() {
        operacionService.setSupervisorPin("PIN-REAL");
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        AutorizarSobreaforoRequestDTO req = new AutorizarSobreaforoRequestDTO(10L, "1234", "Intento inválido");

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> operacionService.autorizarSobreaforo(req, authentication));
    }

    @Test
    @DisplayName("autorizarSobreaforo - Permite escanear e iniciar 1 sesión con aforo lleno y exige re-autorización para una segunda")
    void autorizarSobreaforo_flujoCompletoUnSoloUso() {
        operacionService.setSupervisorPin("PIN-SEG-9988");
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(20);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticket));
        when(sesionJuegoRepository.save(any(SesionJuego.class))).thenAnswer(inv -> {
            SesionJuego s = inv.getArgument(0);
            s.setId(777L);
            return s;
        });

        // 1. Autorizar sobreaforo
        operacionService.autorizarSobreaforo(
                new AutorizarSobreaforoRequestDTO(10L, "PIN-SEG-9988", "Hermano menor"),
                authentication
        );

        // 2. Escanear ticket con aforo lleno (20/20) debe aprobar con permiso vigente
        ValidacionTicketResponseDTO validacion = operacionService.escanearTicket(
                new EscaneoQrRequestDTO(ticketUuid, 10L, LocalDateTime.now()),
                authentication,
                "127.0.0.1"
        );
        assertTrue(validacion.valido());

        // 3. Iniciar sesión consume el permiso de un solo uso
        SesionJuegoResponseDTO sesion = operacionService.iniciarSesion(
                new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now()),
                authentication
        );
        assertEquals(777L, sesion.sesionId());

        // 4. Un segundo ingreso con aforo lleno sin nueva autorización es rechazado con 409
        UUID otroUuid = UUID.randomUUID();
        assertThrows(AforoCompletoException.class, () -> operacionService.iniciarSesion(
                new InicioSesionRequestDTO(otroUuid, 10L, LocalDateTime.now()),
                authentication
        ));
    }

    @Test
    @DisplayName("autorizarSobreaforo - Bloquea tras múltiples intentos fallidos mediante LoginAttemptService")
    void autorizarSobreaforo_bloqueaFuerzaBruta() {
        com.software.territoriodeninos.security.LoginAttemptService attemptService =
                new com.software.territoriodeninos.security.LoginAttemptService();
        operacionService.setLoginAttemptService(attemptService);
        operacionService.setSupervisorPin("PIN-REAL");

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));

        AutorizarSobreaforoRequestDTO reqInvalido = new AutorizarSobreaforoRequestDTO(10L, "BAD", "Prueba");
        for (int i = 0; i < com.software.territoriodeninos.security.LoginAttemptService.MAX_ATTEMPTS; i++) {
            assertThrows(org.springframework.security.access.AccessDeniedException.class,
                    () -> operacionService.autorizarSobreaforo(reqInvalido, authentication));
        }

        assertThrows(CuentaBloqueadaException.class,
                () -> operacionService.autorizarSobreaforo(reqInvalido, authentication));
    }

    @Test
    @DisplayName("registrarSalida - Desde PAUSADA cierra LogIncidentePausa abierto sin calcular exceso falso")
    void registrarSalida_desdePausada_cierraPausaSinExcesoFalso() {
        LocalDateTime now = LocalDateTime.now();
        ticket.setEstadoTicket(EstadoTicket.PAUSADO);
        SesionJuego sesionPausada = SesionJuego.builder()
                .id(300L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(now.minusMinutes(30))
                .horaFin(now.minusMinutes(15))
                .tiempoRestantePausa(600)
                .fechaPausa(now.minusMinutes(5))
                .segundosExceso(0)
                .estadoSesion(EstadoSesionJuego.PAUSADA)
                .build();

        LogIncidentePausa logAbierto = LogIncidentePausa.builder()
                .id(90L)
                .sesionJuego(sesionPausada)
                .atraccion(atraccion)
                .operario(operario)
                .motivo("Descanso")
                .tipoPausa("OPERATIVA")
                .fechaInicioPausa(now.minusMinutes(5))
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(sesionJuegoRepository.findById(300L)).thenReturn(Optional.of(sesionPausada));
        when(logIncidentePausaRepository.findFirstBySesionJuegoIdAndFechaFinPausaIsNullOrderByFechaInicioPausaDesc(300L))
                .thenReturn(Optional.of(logAbierto));

        SesionJuegoResponseDTO response = operacionService.registrarSalida(300L, authentication);

        assertEquals(0, response.segundosExceso());
        assertNotNull(logAbierto.getFechaFinPausa());
        assertTrue(logAbierto.getDuracionSegundos() >= 295);
        verify(logIncidentePausaRepository).save(logAbierto);
        verify(sesionJuegoRepository).save(sesionPausada);
    }

    @Test
    @DisplayName("descontarIntento - Rechaza si sesión está PAUSADA o si la atracción es TEMPORIZADA")
    void descontarIntento_pausadaOTemporizada_lanzaReglaNegocio() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));

        SesionJuego sesionPausada = SesionJuego.builder()
                .id(301L)
                .ticket(ticket)
                .atraccion(otraAtraccion)
                .menor(menor)
                .operario(admin)
                .intentosRestantes(2)
                .estadoSesion(EstadoSesionJuego.PAUSADA)
                .build();
        when(sesionJuegoRepository.findById(301L)).thenReturn(Optional.of(sesionPausada));

        RegistroIntentoEventoDTO req = new RegistroIntentoEventoDTO(1, 10, "Intento");
        assertThrows(ReglaNegocioException.class, () -> operacionService.descontarIntento(301L, req, authentication));

        SesionJuego sesionTemporizada = SesionJuego.builder()
                .id(302L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(admin)
                .intentosRestantes(2)
                .estadoSesion(EstadoSesionJuego.EN_CURSO)
                .build();
        when(sesionJuegoRepository.findById(302L)).thenReturn(Optional.of(sesionTemporizada));

        assertThrows(ReglaNegocioException.class, () -> operacionService.descontarIntento(302L, req, authentication));
    }

    @Test
    @DisplayName("iniciarSesion - Valida edad del menor y rechaza por fuera de rango")
    void iniciarSesion_menorFueraDeRangoEdad_lanzaTicketInvalido() {
        Menor menorMuyPequeno = Menor.builder()
                .id(99L)
                .nombreCompleto("Bebé Pérez")
                .edad(1)
                .fechaNacimiento(LocalDate.now().minusYears(1))
                .cliente(cliente)
                .build();
        Ticket ticketBebe = Ticket.builder()
                .uuidCodigo(ticketUuid)
                .detalleVenta(detalleVenta)
                .menor(menorMuyPequeno)
                .estadoTicket(EstadoTicket.PAGADO)
                .fechaEmision(LocalDateTime.now())
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(0);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticketBebe));

        TicketInvalidoOperacionException ex = assertThrows(TicketInvalidoOperacionException.class,
                () -> operacionService.iniciarSesion(new InicioSesionRequestDTO(ticketUuid, 10L, LocalDateTime.now()), authentication));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatus());
        verify(sesionJuegoRepository, never()).save(any());
    }

    @Test
    @DisplayName("escanearTicket - Rechaza prefijo < 8 hex chars y lanza ConflictoException si es ambiguo")
    void escanearTicket_prefijoCortoOAmbiguo() {
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(atraccionRepository.findById(10L)).thenReturn(Optional.of(atraccion));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(10L), any())).thenReturn(0);

        // Prefijo corto (< 8 hex chars) no debe consultar repositorio por prefijo
        EscaneoQrRequestDTO reqCorto = new EscaneoQrRequestDTO("BOL-A53D60", 10L, LocalDateTime.now());
        assertThrows(RecursoNoEncontradoException.class,
                () -> operacionService.escanearTicket(reqCorto, authentication, "127.0.0.1"));
        verify(ticketRepository, never()).findByUuidCodigoStartingWith(eq("a53d60"), any(org.springframework.data.domain.Pageable.class));

        // Prefijo >= 8 con múltiples coincidencias lanza ConflictoException
        Ticket otroTicket = Ticket.builder().uuidCodigo(UUID.randomUUID()).build();
        when(ticketRepository.findByUuidCodigoStartingWith(eq("a53d6012"), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(ticket, otroTicket));
        EscaneoQrRequestDTO reqAmbiguo = new EscaneoQrRequestDTO("BOL-A53D6012", 10L, LocalDateTime.now());
        assertThrows(ConflictoException.class,
                () -> operacionService.escanearTicket(reqAmbiguo, authentication, "127.0.0.1"));
    }

    @Test
    @DisplayName("iniciarSesion - Atracción EVENTOS_CAIDAS inicia sin horaFin ni duracionSegundos")
    void iniciarSesion_eventosCaidas_dejaHoraFinNulaYDuracionCero() {
        Menor menorMayor = Menor.builder()
                .id(11L)
                .nombreCompleto("Mateo Restrepo")
                .edad(8)
                .fechaNacimiento(LocalDate.now().minusYears(8))
                .cliente(cliente)
                .build();
        DetalleVenta dvEvento = DetalleVenta.builder()
                .id(77L)
                .atraccion(otraAtraccion)
                .menor(menorMayor)
                .tipoTarifa(TipoTarifa.EVENTO)
                .cantidad(1)
                .build();
        Ticket ticketEvento = Ticket.builder()
                .uuidCodigo(ticketUuid)
                .detalleVenta(dvEvento)
                .menor(menorMayor)
                .estadoTicket(EstadoTicket.PAGADO)
                .fechaEmision(LocalDateTime.now())
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("admin@territoriodeninos.com");
        when(authentication.getName()).thenReturn("admin@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("admin@territoriodeninos.com")).thenReturn(Optional.of(admin));
        when(atraccionRepository.findById(20L)).thenReturn(Optional.of(otraAtraccion));
        when(sesionJuegoRepository.countByAtraccionIdAndEstadoSesionIn(eq(20L), any())).thenReturn(0);
        when(ticketRepository.findByUuidCodigo(ticketUuid)).thenReturn(Optional.of(ticketEvento));
        when(sesionJuegoRepository.save(any(SesionJuego.class))).thenAnswer(inv -> {
            SesionJuego s = inv.getArgument(0);
            s.setId(500L);
            return s;
        });

        SesionJuegoResponseDTO dto = operacionService.iniciarSesion(
                new InicioSesionRequestDTO(ticketUuid, 20L, LocalDateTime.now()),
                authentication
        );

        assertNull(dto.horaFin());
        assertEquals(0, dto.duracionSegundos());
        assertEquals(3, dto.intentosTotales());
    }

    @Test
    @DisplayName("reanudarSesion - Preserva tolerancia transcurrida desplazando horaFin por la duración pausada")
    void reanudarSesion_duranteTolerancia_desplazaHoraFinPorDuracionPausa() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime horaFinOriginal = now.minusSeconds(30).minusSeconds(300);
        LocalDateTime fechaPausa = now.minusSeconds(300);

        SesionJuego sesionPausadaEnGracia = SesionJuego.builder()
                .id(105L)
                .ticket(ticket)
                .atraccion(atraccion)
                .menor(menor)
                .operario(operario)
                .horaInicio(horaFinOriginal.minusMinutes(15))
                .horaFin(horaFinOriginal)
                .duracionSegundos(900)
                .tiempoRestantePausa(0)
                .fechaPausa(fechaPausa)
                .segundosExceso(0)
                .estadoSesion(EstadoSesionJuego.PAUSADA)
                .build();

        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getPrincipal()).thenReturn("carlos@territoriodeninos.com");
        when(authentication.getName()).thenReturn("carlos@territoriodeninos.com");
        when(usuarioRepository.findByCorreo("carlos@territoriodeninos.com")).thenReturn(Optional.of(operario));
        when(sesionJuegoRepository.findById(105L)).thenReturn(Optional.of(sesionPausadaEnGracia));
        when(asignacionRepository.findFirstByUsuarioIdAndFechaAsignacionAndEstadoOrderByHoraInicioDesc(
                eq(5L), eq(LocalDate.now()), eq(EstadoAsignacion.ACTIVA)
        )).thenReturn(Optional.of(asignacion));
        when(logIncidentePausaRepository.findFirstBySesionJuegoIdAndFechaFinPausaIsNullOrderByFechaInicioPausaDesc(105L))
                .thenReturn(Optional.empty());

        operacionService.reanudarSesion(105L, authentication);

        long segundosDesdeHoraFinReanudada = java.time.Duration.between(sesionPausadaEnGracia.getHoraFin(), now).toSeconds();
        assertTrue(segundosDesdeHoraFinReanudada >= 28 && segundosDesdeHoraFinReanudada <= 32,
                "Debe conservar ~30s transcurridos de tolerancia en lugar de reiniciar 0s");
    }
}
