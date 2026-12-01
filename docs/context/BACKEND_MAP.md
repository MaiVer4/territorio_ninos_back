# Mapa de Arquitectura y Servicios del Backend
> Fuente de verdad: `src/main/java/com/software/territoriodeninos/**`, `src/main/resources/application.properties`, `pom.xml`, `Dockerfile`, `start-app.sh`. Última sincronización: 2026-12-01 (commit b02c6c0).

## 1. Stack, Convenciones y Reglas de Arquitectura
- **Stack:** Java 21, Spring Boot `4.0.6`, Spring Security + JWT (`jjwt`), Spring Data JPA (Hibernate), Flyway, WebSocket STOMP, ZXing (QR), OpenPDF / CSV, Lombok `1.18.38`.
- **Patrón de Controladores (`*Api` + `*Controller`):**
  - Las anotaciones de OpenAPI/Swagger (`@Tag`, `@Operation`, `@ApiResponses`) viven en la interfaz `*Api.java`.
  - La clase `*Controller.java` implementa `*Api`, define `@RestController`, `@RequestMapping`, `@PreAuthorize` y delega 100% en la interfaz `*Service`.
- **Patrón de Servicios (`*Service` + `*ServiceImpl`):**
  - Inyección por constructor mediante `@RequiredArgsConstructor` (campos `private final`).
  - Transaccionalidad: `@Transactional(readOnly = true)` para consultas, `@Transactional` para escritura. Excepciones como `TicketInvalidoOperacionException` en `OperacionServiceImpl.escanearTicket` usan `noRollbackFor = TicketInvalidoOperacionException.class` para persistir el `LogEscaneoQr` incluso cuando el ticket es rechazado.
- **Mapeo DTOs:** Se usan `record` de Java en casi todos los DTOs, con constructores secundarios, métodos estáticos `fromEntity(...)`, `@JsonAlias` (entrada) y `@JsonProperty` (salida) para reconciliar nombres con `territorio-front`. Solo `UsuarioMapper` usa clase dedicada.

---

## 2. Mapa de Paquetes (`com.software.territoriodeninos`)
| Paquete | Propósito |
| :--- | :--- |
| `config/` | `SecurityConfig` (JWT stateless, CORS), `WebSocketConfig` (`/ws-operacion`), `SwaggerConfig`, `PostgresConstraintInitializer` (índices únicos parciales). |
| `controller/` | 16 controladores bajo `/api/...` (14 con pares `*Api.java` + `*Controller.java`, `TiendaPublicaController` y `AlquilerPublicoController`). |
| `dto/` | DTOs de dominio y paquete dedicado `dto/tienda/` para compras online. |
| `entity/` | 19 entidades JPA mapeadas a PostgreSQL. |
| `exception/` | `GlobalExceptionHandler` + 11 excepciones de dominio (`ReglaNegocioException`, `RecursoNoEncontradoException`, `ConflictoException`, `TurnoConflictoException`, `TicketInvalidoOperacionException`, etc.). |
| `mapper/` | `UsuarioMapper`. |
| `repository/` | 19 interfaces `JpaRepository` con queries JPQL y nativas para reportes, aforo y búsqueda flexible de tickets. |
| `security/` | `JwtAuthenticationFilter`, `JwtUtil`, `AuthenticatedUserProvider`, `LoginAttemptService` (rate limit usuario/IP/sobreaforo), `TokenBlacklistService` (revocación JWT en memoria con TTL), `WebSocketSessionRegistry`. |
| `service/` | 20 servicios (`*Service` + `*ServiceImpl`), más `TiendaCatalogoService`, `OperacionWebSocketPublisher`, `SesionJuegoMonitorScheduler` y `LogEscaneoQrService`. |
| `util/` | 13 Enums de dominio (`CanalVenta`, `MetodoPago.esHabilitadoOnline`, etc.) + `FechaParametroUtil`, `HashUtil`, `IdempotencyUtil`, `TicketPrintFormatter`, `ImagenUrlValidator`, `PaginacionUtil`, `TransaccionUtil`. |

---

## 3. Catálogo de Servicios (`service/`)
| Servicio (`*ServiceImpl`) | Métodos Públicos Clave | Responsabilidad (1 línea) | Dependencias Clave |
| :--- | :--- | :--- | :--- |
| `AuthServiceImpl` | `login`, `generarTokenRecuperacion`, `cambiarContrasena`, `cerrarSesion`, `purgarTokensExpirados` | Autenticación JWT, bloqueo por intentos fallidos, reset de password con token SHA-256, logout con blacklist y cierre de asignación `ACTIVA` para `OPERARIO`. | `UsuarioRepository`, `AsignacionOperarioRepository`, `JwtUtil`, `LoginAttemptService`, `TokenBlacklistService`, `EmailService` |
| `UsuarioServiceImpl` | `registrar`, `obtenerTodos`, `obtenerPorId`, `actualizar`, `cambiarPassword`, `inactivar`, `activar`, `obtenerPorRol`, `eliminar` | CRUD de colaboradores, validación IDOR en `obtenerPorId` (solo propio ID o `ADMINISTRADOR`), complejidad de clave y revocación de sesión. | `UsuarioRepository`, `RolRepository`, `PasswordEncoder`, `UsuarioMapper` |
| `ClienteServiceImpl` | `buscarPorDocumento`, `registrarCliente`, `actualizarCliente` | Registro y búsqueda de adultos responsables y sincronización de su lista de `Menor`. | `ClienteRepository`, `MenorRepository` |
| `AtraccionServiceImpl` | `crear`, `obtenerTodas`, `obtenerActivas`, `obtenerPorId`, `actualizar`, `cambiarEstado`, `eliminar`, `obtenerCatalogoVenta`, `invalidarCacheCatalogo` | Gestión de atracciones (`obtenerTodas(incluirInactivas)` exclusivo `ADMIN`, `COORDINADOR` limitado a `ACTIVO`/`FUERA_DE_SERVICIO`, `ADMIN` puede cambiar estado libremente entre los 4 estados, retorna `ocupacionActiva`, `tieneOperarioAsignado` y `reportesAbiertos`, eventos WS/caché en `afterCommit`) y catálogo POS en batch. | `AtraccionRepository`, `AsignacionOperarioRepository`, `ReporteAtraccionRepository`, `TarifaTiempoRepository`, `TarifaEventoRepository`, `SesionJuegoRepository`, `EstimadorIngresoService`, `OperacionWebSocketPublisher` |
| `TarifaTiempoServiceImpl` / `TarifaEventoServiceImpl` | `crear`, `obtenerPorAtraccion`, `obtenerPorId`, `actualizar`, `eliminar` | CRUD de bloques de tiempo (`TEMPORIZADA`) y paquetes de intentos (`EVENTOS_CAIDAS`). | `TarifaTiempoRepository` / `TarifaEventoRepository`, `AtraccionRepository` |
| `AsignacionOperarioServiceImpl` | `asignar`, `reasignar`, `finalizar`, `obtenerActivas`, `obtenerActivaPorOperario`, `obtenerActivasPorAtraccion`, `obtenerHistorialPorOperario` | Vincula un operario a una atracción garantizando máximo 1 asignación `ACTIVA` por operario (`saveAndFlush` previo en reasignación). | `AsignacionOperarioRepository`, `UsuarioRepository`, `AtraccionRepository` |
| `TurnoCajaServiceImpl` | `abrirTurno`, `obtenerTurnoActivo`, `cerrarTurno`, `registrarArqueo`, `obtenerHistorialTurnos` | Ciclo de caja con **cierre ciego** (`obtenerTurnoActivo` oculta `ventasEfectivoSistema`), arqueo y conciliación de efectivo. | `TurnoCajaRepository`, `UsuarioRepository`, `AuthenticatedUserProvider` |
| `AforoValidatorServiceImpl` | `validarCapacidadAtraccion`, `validarConsistenciaTarifa`, `validarItemsVenta` | Verifica estado activo de la atracción, calcula cupos libres (permitiendo sobreventa con ingreso diferido) y valida que el `precioUnitario` coincida con la tarifa vigente. | `AtraccionRepository`, `TarifaTiempoRepository`, `TarifaEventoRepository`, `SesionJuegoRepository` |
| `EstimadorIngresoServiceImpl` | `estimar`, `estimarProximoIngreso`, `estimarProximoIngresoBatch` | Calcula la hora estimada de ingreso (`null` = `AHORA`) mediante cola FIFO sobre sesiones activas y boletas `PAGADO`, con método batch sin N+1 (omite no-`ACTIVO`). | `SesionJuegoRepository`, `TicketRepository`, `TarifaTiempoRepository` |
| `VentaCalculoServiceImpl` | `cotizarVenta`, `calcularDesgloseIvaIncluido` | Calcula subtotales por línea, descuento, base gravable e impuestos bajo política unificada de **IVA incluido** según `ConfiguracionParque`. | `ConfiguracionParqueRepository`, `AforoValidatorService` |
| `VentaServiceImpl` | `procesarVenta`, `obtenerVentaPorId`, `obtenerVentasPorTurno`, `listarVentasPorTurno` | Ejecuta venta transaccional asociada al turno abierto con total consistente (sin variar por monto entregado), precarga tarifas en batch (`findAllById`), emite `Ticket`s con UUID único y registra `AuditoriaTicket`. | `VentaRepository`, `TicketRepository`, `TurnoCajaRepository`, `TarifaTiempoRepository`, `TarifaEventoRepository`, `UUIDGeneratorService`, `AuditoriaOperacionService` |
| `TicketServiceImpl` | `buscarTickets`, `obtenerTicketPorUuid` | Consulta de boletas por UUID completo, prefijo corto (8 chars), documento de cliente/menor o nombre. | `TicketRepository`, `TarifaTiempoRepository` |
| `QrCodeServiceImpl` | `generarQrPng`, `generarQrBase64`, `generarQrTicketPng`, `generarQrTicketBase64` | Generación de imágenes QR (PNG/Base64) mediante ZXing a partir del `uuidCodigo`. | `TicketRepository` |
| `TicketPrintServiceImpl` | `generarPayloadImpresion`, `reimprimirTicket` | Construye tirilla de texto plano (58/80mm) y audita reimpresiones (`LogReimpresion` + `AuditoriaTicket`). | `TicketRepository`, `ConfiguracionParqueService`, `TicketPrintFormatter`, `LogReimpresionRepository` |
| `OperacionServiceImpl` | `obtenerEstacionActiva`, `escanearTicket`, `iniciarSesion`, `obtenerCola`, `pausarSesion`, `reanudarSesion`, `pausaGeneral`, `registrarSalida`, `descontarIntento`, `sincronizarReloj`, `obtenerAforoActual`, `vincularEstacion`, `desvincularEstacion`, `autorizarSobreaforo` | Motor operativo de atracciones: validación QR, guarda `ACTIVO` en `iniciarSesion`, autorización de sobreaforo (`SUPERVISOR_PIN` o clave `ADMIN`/`COORD`), lock pesimista + `saveAndFlush` en estación y emisión WS en `afterCommit`. | `TicketRepository`, `SesionJuegoRepository`, `LogEscaneoQrRepository`, `LogIncidentePausaRepository`, `AsignacionOperarioRepository`, `AtraccionRepository`, `UsuarioRepository`, `PasswordEncoder`, `OperacionWebSocketPublisher`, `AuditoriaOperacionService` |
| `SesionJuegoMonitorScheduler` | `monitorearSesionesPreExpiracion` (`@Scheduled(fixedRate = 5000)`) | Revisa cada 5s sesiones `EN_CURSO` para disparar alertas WS de pre-expiración (`<= 120s`) y tiempo expirado (`<= 0s`). | `SesionJuegoRepository`, `OperacionWebSocketPublisher`, `OperacionService` |
| `ConciliacionTurnoServiceImpl` | `obtenerReporteTurnos`, `obtenerDetalleTurno`, `obtenerRotacionAtracciones` | Consolida cierres de caja (`CUADRADO`/`SOBRANTE`/`FALTANTE`), desglose de ventas/boletas y métricas de rotación. | `TurnoCajaRepository`, `VentaRepository`, `SesionJuegoRepository`, `TicketRepository` |
| `EstadisticasReporteServiceImpl` | `obtenerHorasPico`, `obtenerDistribucionMetodosPago`, `obtenerEvolucionIngresosUltimos7Dias`, `obtenerDatosGraficos` | Agrega series estadísticas reales para gráficos gerenciales y consolida `ReporteGraficosDTO` (por hora 8:00–20:00, semanal y mensual por semanas `Sem 1..Sem 4`). | `SesionJuegoRepository`, `VentaRepository` |
| `ExportacionReporteServiceImpl` | `exportarPdf`, `exportarCsv` | Genera archivos descargables PDF y CSV UTF-8 con BOM para reportes de turnos, rotación e incidentes. | `ConciliacionTurnoService`, `AuditoriaOperacionService`, `ConfiguracionParqueService` |
| `AuditoriaOperacionServiceImpl` | `registrarTransicionTicket`, `consultarTimelinePorCriterio`, `consultarIncidentes` | Bitácora inmutable de cambios de estado de boletas (`auditoria_tickets`) y consulta de pausas/incidentes. | `AuditoriaTicketRepository`, `LogIncidentePausaRepository`, `TicketRepository` |
| `ReporteAtraccionServiceImpl` | `crear`, `listar`, `obtenerPorId`, `actualizarEstado` | Gestión de reportes de novedades en atracciones; impide reactivar (`ConflictoException`) si existen otros reportes abiertos (`countByAtraccionIdAndEstadoNotAndIdNot`). | `ReporteAtraccionRepository`, `AtraccionRepository`, `AtraccionService`, `AuthenticatedUserProvider` |
| `TiendaServiceImpl` | `obtenerCatalogoPublico`, `procesarCompraOnline`, `consultarBoletosActivos` | Compras online públicas: delega catálogo en `TiendaCatalogoService`, honeypot, validación estricta de tarifas/`MetodoPago.esHabilitadoOnline`, sin sobrescribir PII existente, consulta 2FA (`documento` + `correo`/`codigoOrden`) y correo `@Async` en `afterCommit`. | `TiendaCatalogoService`, `AtraccionRepository`, `TarifaTiempoRepository`, `TarifaEventoRepository`, `ClienteRepository`, `MenorRepository`, `VentaRepository`, `TicketRepository`, `ConfiguracionParqueRepository`, `AuditoriaTicketRepository`, `EstimadorIngresoService`, `EmailService` |
| `TiendaCatalogoService` | `obtenerCatalogoPublico` | Construcción batch sin N+1 del catálogo público de atracciones activas con tarifas, cupos en tiempo real, próximo ingreso estimado e impuesto aplicable. | `AtraccionRepository`, `TarifaTiempoRepository`, `TarifaEventoRepository`, `ConfiguracionParqueRepository`, `SesionJuegoRepository`, `EstimadorIngresoService` |
| `AlquilerServiceImpl` | `obtenerConfiguracionPublica`, `obtenerCatalogoPublico`, `crearReservaPublica`, `consultarReservaPublica`, `listarTodosPaquetes`, `listarTodosPaquetesPaginado`, `crearPaquete`, `actualizarPaquete`, `cambiarEstadoPaquete`, `listarReservas`, `listarReservasPaginado`, `actualizarReservaAdmin` | Gestión completa de Tienda Pública y Alquileres (`pagoSimuladoHabilitado=false` en prod, idempotencia por `Idempotency-Key`, validación `ImagenUrlValidator`, bloqueo en estados terminales `CANCELADA`/`FINALIZADA`, código seguro vía `TiendaWebhookHelper` y correo tras commit) + CRUD y paginación administrativa. | `PaqueteAlquilerRepository`, `ReservaAlquilerRepository`, `ConfiguracionParqueService`, `EmailService`, `TiendaWebhookHelper` |
| `ConfiguracionParqueServiceImpl` | `obtenerConfiguracion`, `actualizarConfiguracion` | Lectura (`@Transactional(readOnly = true)`, fallback resiliente ante carrera por `DataAccessException`) y actualización preservando `pieTicketLegal`; difunde WS `CONFIGURACION_ACTUALIZADA` en `afterCommit`. | `ConfiguracionParqueRepository`, `OperacionWebSocketPublisher` |
| `EmailServiceImpl` | `enviarCorreoRecuperacion`, `enviarBoletasCompraOnline` | Envío `@Async` (`@EnableAsync`) y resiliente de correos SMTP para restablecimiento de contraseña y confirmación de compra online con desglose de boletas. | `JavaMailSender` |

---

## 4. Flujos de Negocio Críticos (Paso a Paso)
1. **Apertura, Arqueo y Cierre Ciego de Caja (`TurnoCajaServiceImpl`):**
   - `abrirTurno`: Resuelve cajero con `AuthenticatedUserProvider` -> verifica que no tenga turno `ABIERTO` -> crea `TurnoCaja(estado=ABIERTO)`.
   - `obtenerTurnoActivo`: Devuelve `TurnoCajaResponseDTO.fromEntityCiego(...)` con `ventasEfectivoSistema = null` para que el taquillero no vea cuánto efectivo espera el sistema antes de declarar su conteo físico.
   - `registrarArqueo` / `cerrarTurno`: Suma ventas con `metodoPago == EFECTIVO` del turno -> calcula `totalEsperado = montoBase + ventasEfectivo` -> calcula `diferencia = montoEfectivoReportado - totalEsperado` -> en `cerrarTurno` cambia estado a `CERRADO`.
2. **Procesamiento de Venta y Emisión de Boletas (`VentaServiceImpl.procesarVenta`):**
   - Verifica turno `ABIERTO` del cajero -> valida aforo y precios (`AforoValidatorService`) -> calcula impuestos (`VentaCalculoService`) -> guarda `Venta` (`congelada=true`) y `DetalleVenta` -> por cada unidad en `cantidad`, genera un `Ticket` con `UUIDGeneratorService.generarUuidUnico()` en estado `PAGADO` -> registra hito inicial en `AuditoriaOperacionService.registrarTransicionTicket` -> invalida caché de catálogo.
3. **Escaneo QR e Inicio de Sesión en Atracción (`OperacionServiceImpl`):**
   - `escanearTicket`: Limpia el string recibido (`resolverTicketFlexible`: soporta UUID completo o prefijo de 8 hex con o sin `TDN-`). Verifica que el ticket exista, esté `PAGADO`, corresponda a la atracción, cumpla rango de edad del menor y haya aforo disponible. Registra **siempre** el intento en `LogEscaneoQr` y retorna `ValidacionTicketResponseDTO`.
   - `iniciarSesion`: Cambia `Ticket` a `EN_USO` (`fechaConsumo = now()`), crea `SesionJuego` (`EN_CURSO`, calcula `horaFin` según `duracionMinutos` o `intentosRestantes` según `TarifaEvento`), registra `AuditoriaTicket` y publica evento STOMP `NUEVO_INGRESO`.

---

## 5. Variables de Entorno, Comandos y Tests
- **Variables de entorno (`application.properties`):**
  - `DB_URL` (`jdbc:postgresql://localhost:5432/territorioNinos`), `DB_USERNAME` (`postgres`), `DB_PASSWORD` (`postgres`), `DDL_AUTO` (`update`), `FLYWAY_ENABLED` (`true`).
  - `JWT_SECRET` (**obligatorio** en ejecución, >= 32 bytes para HMAC-SHA), `JWT_EXPIRATION_HOURS` (`24`), `FRONTEND_URL` (`http://localhost:4200`).
  - `MAIL_HOST` (`localhost`), `MAIL_PORT` (`2525`), `MAIL_USERNAME` (`test`), `MAIL_PASSWORD` (`test`).
  - `SUPERVISOR_PIN` (opcional, vacío por defecto, PIN operativo para sobreaforo), `SWAGGER_ENABLED` (`true` por defecto, controla `springdoc.swagger-ui.enabled`), `APP_TIMEZONE` (`America/Bogota` por defecto; aplica a JVM, Jackson, Hibernate JDBC y `Dockerfile`).
- **Ejecución y Tests:**
  - Compilar y correr tests unitarios/integración (usa H2): `./mvnw test` (o `./mvnw test -Dtest=NombreTest`).
  - Levantar aplicación local: `./start-app.sh` o `./mvnw spring-boot:run`.
  - Script E2E en vivo: `./prueba-funcional-en-vivo.sh`.

---

## 6. Guía Rápida: "¿Dónde tocar para...?"
| Tarea | Archivos exactos a consultar/editar |
| :--- | :--- |
| Agregar/modificar un campo en una tabla | `entity/<Entidad>.java` + nueva migración `src/main/resources/db/migration/V10__*.sql` + actualizar `docs/context/DATABASE_SCHEMA.md` |
| Cambiar reglas de acceso o roles de un endpoint | `config/SecurityConfig.java` y `@PreAuthorize` en `controller/<Modulo>Controller.java` |
| Modificar cálculo de IVA, subtotal o cotización POS | `service/VentaCalculoServiceImpl.java` y `service/VentaServiceImpl.java` |
| Ajustar validación de QR, pausas, caídas o aforo | `service/OperacionServiceImpl.java` y `service/SesionJuegoMonitorScheduler.java` |
| Cambiar formato de tirilla impresa (58mm/80mm) | `util/TicketPrintFormatter.java` y `service/TicketPrintServiceImpl.java` |
| Ajustar reportes financieros, PDF/CSV o auditoría | `service/ConciliacionTurnoServiceImpl.java`, `ExportacionReporteServiceImpl.java`, `AuditoriaOperacionServiceImpl.java` |

## 7. Remediación Fases 1–5 (2026-11-26)
- **Nuevos componentes:** `util/TransaccionUtil.ejecutarDespuesDeCommit` (única implementación afterCommit; usada por `OperacionServiceImpl`, `TiendaServiceImpl`, `AtraccionServiceImpl`, `SesionJuegoMonitorScheduler`, `ConfiguracionParqueServiceImpl`), `config/AsyncConfig` (pool @Async 2–4 hilos, cola 200, `CallerRunsPolicy`), `event/CatalogoInvalidadoEvent` + `CatalogoInvalidadoListener` (`@TransactionalEventListener(AFTER_COMMIT)`), `util/PaginacionUtil`, `TarifaResolucionService`, `TiendaRateLimitService`, `SesionJuegoMapper`, `SobreaforoAuthorizationService`, `TiendaWebhookHelper`.
- **Seguridad de correo:** `EmailServiceImpl` sanitiza saltos de línea en cabeceras/asunto y enmascara direcciones en logs (`enviarBoletasCompraOnline` con `@Async` acotado por `AsyncConfig`; `enviarCorreoRecuperacion` síncrono).
- **Caché de catálogo:** `AtraccionServiceImpl` usa Caffeine (`app.catalogo.cache-ttl-ms`), invalidada tras commit.
- **Reportes con agregación SQL:** `VentaRepository.sumarVentasValidasPorTurnos / sumVentasDiariasPorRango / sumVentasPorHoraEnRango`, `SesionJuegoRepository.countSesionesPorHoraEnPeriodo / countSesionesPorAtraccionYHora` (sin cargar entidades en `ConciliacionTurnoServiceImpl` y `EstadisticasReporteServiceImpl`).
- **Sin N+1:** pre-carga con `findAllById`/`saveAll` en `VentaServiceImpl`, `TiendaServiceImpl`, `AforoValidatorServiceImpl`; auditorías y usuarios en lote en `AuditoriaOperacionServiceImpl`.
- **Política fiscal:** IVA incluido en Taquilla, Tienda y `VentaCalculoService`.
- **Limpieza:** eliminados 28 métodos de repositorio sin uso y reducida la complejidad de `OperacionServiceImpl` y `TiendaServiceImpl` mediante extracción de colaboradores cohesivos.
- **Alquileres e imágenes públicas:** `AlquilerService` / `AlquilerServiceImpl`, `PaqueteAlquilerRepository` (limpio sin `findByCodigoIgnoreCase`), `ReservaAlquilerRepository` (con `findByIdempotencyKey` y variantes `Pageable`), `AlquilerAdminController` (paginado opcional vía `PaginacionUtil.responderPage`), `AlquilerPublicoController` (extraído desde `TiendaPublicaController`), `TiendaCatalogoService`, `ImagenUrlValidator`, `EmailService.enviarConfirmacionReservaAlquiler`, y `imagenUrl` en `Atraccion` y catálogo de venta.

## 8. Hardening P0/P1/P2 (2026-12-01)
- **Concurrencia e Idempotencia:** `TurnoCajaRepository.findTurnosAbiertosPorUsuarioForUpdate` (`PESSIMISTIC_WRITE`) en apertura/cierre/venta; `VentaServiceImpl.actualizarBalanceCajaSiAplica` actualiza saldo sin mutar entidad gestionada tras bulk UPDATE; `TiendaServiceImpl` y `AlquilerServiceImpl` validan SHA-256 fingerprint vía `IdempotencyUtil` + recuperación TOCTOU con `PlatformTransactionManager` (`REQUIRES_NEW`), precargando tarifas vía `TarifaMapBundle` y snapshots de menor en `DetalleVenta`.
- **Seguridad y Auditoría Aislada:** `SobreaforoAuthorizationService` ejecuta BCrypt fuera de transacción (`NOT_SUPPORTED` + `TransactionTemplate` + rate-limit `LoginAttemptService`) sin escaneo global de claves; `LogEscaneoQrService` encapsula `TransactionTemplate(REQUIRES_NEW)` en `try/catch` para no propagar `UnexpectedRollbackException`; `ConfiguracionParqueServiceImpl` valida URLs HTTPS de Google Maps y recupera duplicados en `REQUIRES_NEW`; `AsyncConfig` usa rejection handler no bloqueante con log de error.
- **Rendimiento, Caché y Consultas:** Eliminado `@EntityGraph` sobre `Page` en `ReservaAlquilerRepository` (`HHH90003004`); `TicketRepository.findByUuidCodigoStartingWith` paginado (`PageRequest.of(0, 2)`); `SesionJuegoMonitorScheduler` con `@EntityGraph` completo y `TransactionTemplate` por sesión; cachés Caffeine (5s) en `TiendaCatalogoService` y `AtraccionServiceImpl` (`NOT_SUPPORTED`) invalidadas post-commit.
- **Operación y Reportes P2:** `OperacionServiceImpl` deja `horaFin = null` y `duracionSegundos = 0` en `EVENTOS_CAIDAS`, y desplaza `horaFin` según duración pausada al reanudar para conservar tolerancia; `EstadisticasReporteServiceImpl` amplía `obtenerHorasPico` a 13 franjas (`08:00 - 21:00`) y elimina `esVentaValida`; eliminado `util/FechaUtils` (+ `FechaUtilsTest`).
