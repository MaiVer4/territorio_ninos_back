# Mapa de Arquitectura y Componentes del Frontend (`territorio-front`)
> Fuente de verdad: `/home/vera/Downloads/territorio-front/src/app/**`, `package.json`, `angular.json`. Última sincronización: 2026-12-01 (commit a3489b4).

## 1. Stack, Convenciones y Reglas de Desarrollo
- **Stack:** Angular `21.2.0` (100% Standalone Components), Signals (`signal`, `computed`, `effect`), RxJS (`HttpClient`), Tailwind CSS `3.4.19`, Angular Material Icons (`material-symbols-outlined`), STOMP/WebSocket, Vitest `4.0.8`.
- **Convenciones obligatorias para agentes:**
  - **Sin NgModules:** Todo componente es `standalone: true` (por defecto en Angular 21) y se carga con `loadComponent` en `app.routes.ts`.
  - **Inyección de dependencias:** Preferir `inject(Servicio)` en lugar de constructores largos.
  - **Estado reactivo:** Usar Angular Signals expuestos en los servicios (`readonly estado = this._estado.asReadonly()`) y `computed()` para estado derivado.
  - **URL Base de API:** Configurada en `src/environments/environment.development.ts` (`http://localhost:8080/territorioninos/api`) y `environment.ts` (`/territorioninos/api` vía reverse proxy Nginx).
  - **Tests:** Se ejecutan con **Vitest** (`npm test` / `npx vitest run`), usando `vi.fn()` para mocks y `TestBed` de Angular.

---

## 2. Mapa de Rutas, Guards y Roles (`src/app/app.routes.ts`)
| Ruta | Componente | Guard | Roles Permitidos (`data.roles`) |
| :--- | :--- | :--- | :--- |
| `/` | `TiendaLandingComponent` | — | Público (Cara principal del parque) |
| `/tienda` | *(Redirección a `/`)* | — | Público |
| `/mis-boletos` | `MisBoletosComponent` | — | Público |
| `/login` | `LoginComponent` | — | Público |
| `/forgot-password` | `ForgotPasswordComponent` | — | Público |
| `/reset-password` | `ResetPasswordComponent` | — | Público |
| `/unauthorized` | `UnauthorizedComponent` | — | Público |
| `/taquilla/apertura` | `AperturaComponent` | `authGuard` | `TAQUILLERO`, `ADMINISTRADOR` |
| `/taquilla/pos` | `TaquillaPosComponent` | `authGuard` (+ verificación de caja activa) | `TAQUILLERO`, `ADMINISTRADOR` |
| `/taquilla/consulta` | `ConsultaTicketsComponent` | `authGuard` | `TAQUILLERO`, `ADMINISTRADOR` |
| `/operario/seleccion` | `OperarioSeleccionComponent` | `authGuard` | `OPERARIO`, `COORDINADOR`, `ADMINISTRADOR` |
| `/coordinador` | `CoordinadorPanelComponent` | `authGuard` | `COORDINADOR`, `ADMINISTRADOR` |
| `/admin` (Layout padre) | `AdminLayoutComponent` | `authGuard` (`canActivate` + `canActivateChild`) | `ADMINISTRADOR` |
| `/admin/dashboard` | `AdminDashboardComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/atracciones` | `AtraccionesComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/asignaciones` | `AsignacionesComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/colaboradores` (alias `/admin/usuarios`) | `ColaboradoresComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/reportes` | `ReportesComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/turnos` | `TurnosComponent` | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/auditoria` | `AuditoriaComponent` (Pestañas: Expediente, Incidentes, Logs, Novedades y Daños) | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/novedades` | *(Redirección funcional a `/admin/auditoria?tab=novedades`)* | Hereda `authGuard` | `ADMINISTRADOR` |
| `/admin/configuracion` | `ConfiguracionComponent` | Hereda `authGuard` | `ADMINISTRADOR` |

### Comportamiento de Guards e Interceptors (`src/app/core/`)
- **`authGuard` (`core/guards/auth.guard.ts`):** Verifica `authService.isAuthenticated()`. Si no está autenticado, redirige a `/login?returnUrl=<url>`. Si está autenticado pero su rol no está en `data.roles` (buscando recursivamente en rutas padre), redirige a `/unauthorized`.
- **`jwtInterceptor` (`core/interceptors/jwt.interceptor.ts`):** Lee `localStorage.getItem('tdn_jwt_token')` e inyecta `Authorization: Bearer <token>` **únicamente** en URLs internas (`/api` o `environment.apiUrl`), excluyendo `/api/auth/login`, `/forgot-password`, `/reset-password` y rutas públicas `/api/tienda/`. Registra errores vía `LoggerService`.
- **`errorInterceptor` (`core/interceptors/error.interceptor.ts`):**
  - En `401` (fuera de `/auth/login`, `/auth/logout`, `/auth/reset-password`, `/auth/forgot-password` y `/tienda/`): ejecuta `authService.logout(true)` para limpiar sesión sin bucle circular.
  - En `403` y `400..499` (fuera de rutas públicas/auth): extrae `error.error?.detalles || error.error?.mensaje || error.error?.message` y dispara toast con `NotificationService.error(...)`.

---

## 3. Catálogo de Servicios (`src/app/core/services/`)
| Servicio | Endpoints Backend que Consume | Signals / Estado Expuesto | Responsabilidad Principal |
| :--- | :--- | :--- | :--- |
| `AuthService` | `POST /auth/login`, `POST /auth/logout`, `POST /auth/forgot-password`, `PATCH /auth/reset-password` | `currentUser`, `currentUserName`, `currentUserInitials` | Gestión de sesión JWT fail-closed (`exp` finito requerido, `getRole()` sin fallback manipulable en `localStorage`, limpieza de `CajaService`/`OperacionService`/`OfflineQueueService`/`AdminNotificacionesService` vía `Injector` al cerrar sesión). |
| `CajaService` | `GET /turnos/activo`, `POST /turnos/abrir`, `POST /turnos/cerrar`, `POST /turnos/{id}/arqueo`, `GET /turnos` | `turnoActual` | Apertura de turno, consulta de turno activo (cierre ciego), arqueo por denominaciones y cierre de caja. |
| `ClienteService` | `GET /clientes/documento/{doc}`, `POST /clientes`, `PUT /clientes/{id}` | — | Búsqueda de adulto responsable por documento y registro/actualización junto con sus menores. |
| `AtraccionService` | `GET /atracciones`, `GET /atracciones/activas`, `GET /ventas/catalogo`, `GET /atracciones/{id}`, `POST /atracciones`, `PUT /atracciones/{id}`, `DELETE /atracciones/{id}` | — | CRUD de atracciones, consulta de atracciones activas y carga del catálogo de venta POS con tarifas y cupos en tiempo real. |
| `TarifaService` | `GET/POST/PUT/DELETE /tarifas-tiempo...` y `/tarifas-evento...` | — | Gestión de bloques de tiempo (`TarifaBloque`) y paquetes de intentos (`TarifaEvento`) por atracción. |
| `VentaCalculoService` | *(Cálculo local)* | — | Cálculo unificado de subtotales, **IVA incluido** (`PORCENTAJE_IVA_DEFAULT = 0`), cambio en efectivo y armado de `ResumenLiquidacionPOS`. |
| `ColaEmisionService` | `POST /ventas/procesar` (`sincronizarVentaBackend`) | `ordenes`, `ordenReciente`, `boletasGeneradas`, `historialTicketsTurno`, `ordenesPendientes` | Orquesta construcción de orden física (`construirOrdenFisica`), registro tras confirmación (`registrarOrdenEnCola`) y reconciliación por `idVenta`/UUID/`ingresoTexto` (`reconciliarOrdenConBackend`), sin suscripciones ocultas ni payload duplicado. |
| `PrintService` | *(Usa `ConfiguracionService` + `window.print()`)* | `imprimiendo`, `ordenEnImpresion`, `boletasEnImpresion`, `anchoPapelMm`, `configParque` | Normaliza configuración fiscal/impresión (`aplicarConfiguracion`), inyecta `@page` dinámico de `58mm`/`80mm` y lanza diálogo de impresión. |
| `TicketConsultaService` | `GET /tickets/buscar?criterio=`, `GET /tickets/{uuid}` | — | Búsqueda de boletas en taquilla y cálculo de estado visual (`PAGADO`, `EN_USO`, `CONSUMIDO`) y tiempo restante. |
| `TicketReimpresionService` | `POST /tickets/{uuid}/reimprimir` | `historialReimpresiones`, `ultimaReimpresion`, `procesandoReimpresion` | Solicita reimpresión justificada (`ATASCO_PAPEL`, `FALTA_PAPEL`, `BOLETA_ILEGIBLE`), marca boleta como `REIMPRESIÓN` y soporta cola offline. |
| `AsignacionService` | `GET /asignaciones/activas`, `POST /asignaciones`, `DELETE /asignaciones/{id}` | — | Asignación y liberación de operarios en estaciones de trabajo. |
| `OperacionService` | `GET /operario/estacion-activa`, `POST /operacion/vincular`, `POST /operacion/desvincular`, `POST /operacion/autorizar-sobreaforo`, `POST /operacion/escanear`, `POST /operacion/iniciar-sesion`, `GET /operacion/cola/{id}`, `POST /operacion/sesiones/{id}/pausar|reanudar|salida|descontar-intento`, `POST /operacion/atraccion/{id}/pausa-general` | `estacionActiva`, `colaActiva`, `resultadoValidacionActual`, `paradaEmergenciaActiva`, `ocupacionActual`, `capacidadMaxima`, `colaOrdenadaPorUrgencia` | Motor de la vista de operario: vinculación asíncrona, autorización de sobreaforo, validación QR fail-closed, `Subject + switchMap` en `sincronizarColaDesdeServidor`, gestión de suscripciones en `Subscription`/`ngOnDestroy` y delegación de sincronización/despacho offline a `OperacionOfflineSyncService`. |
| `OperacionOfflineSyncService` | `POST /operacion/sincronizar-evento`, `POST /operacion/{evento}` | — | Servicio cohesivo para sincronización secuencial de cola offline, despacho de eventos HTTP/contingencia y resolución diferida de `sesionId` locales con limpieza en `ngOnDestroy`. |
| `LoggerService` | *(Solo consola en `!environment.production`)* | — | Logging centralizado condicional por entorno (adoptado en `AuthService`, `jwtInterceptor` y `ScannerQrComponent`). |
| `OfflineQueueService` | *(Persistencia en `localStorage`)* | `accionesPendientes`, `accionesDescartadas`, `totalPendientes`, `hayAccionesPendientes` | Encola acciones operativas cuando se pierde conexión y las reintenta al reconectar. |
| `WebsocketService` | STOMP `/territorioninos/ws-operacion` (`/topic/atraccion/{id}`, `/topic/operacion/dashboard`, `/topic/admin/dashboard`) | `connected`, `estadoConexion`, `serverTimeOffsetMs`, `ultimoMensajeRecibido`, `occupancy$` | Sincronización en tiempo real de colas y aforo para dashboard/POS con reconexión backoff/online en `dashboardAdminActivo` y desconexión automática vía `effect()` cuando `authService.currentUser()` pasa a `null`. |
| `ReporteService` | `GET /reportes/turnos`, `GET /reportes/turnos/{id}/detalle`, `GET /reportes/rotacion-atracciones`, `GET /reportes/graficos`, `GET /reportes/exportar/csv|pdf` | `descargandoArchivo`, `formatoDescargaActivo` | Reportes de conciliación de caja, rotación de atracciones, series estadísticas reales y descarga de blobs PDF/CSV sin fallbacks mock silenciosos (notificando errores reales y normalizando fechas vía `core/utils/date.util.ts`). |
| `AuditoriaService` | `GET /auditoria/tickets/{criterio}`, `GET /auditoria/incidentes` | — | Consulta de línea de tiempo inmutable de un ticket y bitácora de incidentes/pausas (> 5 min resaltados). |
| `ConfiguracionService` | `GET /configuracion`, `PUT /configuracion` | — | Lectura y actualización de datos fiscales del parque, ancho de papel y tiempo de gracia. |
| `UsuarioService` | `GET/POST/PUT/DELETE /usuarios` | — | Gestión de colaboradores (`ADMINISTRADOR`, `TAQUILLERO`, `OPERARIO`). |
| `NotificationService` / `SoundNotificationService` / `PosAudioService` | *(UI / Web Audio API)* | `sonidoHabilitado`, `vibracionHabilitada` | Toasts (`ToastNotificationComponent`), sonidos de confirmación de pago POS, beep de escaneo QR y alarma sonora/vibración de tiempo agotado. |
| `TiendaService` | `GET /tienda/catalogo`, `POST /tienda/comprar`, `GET /tienda/mis-boletos`, `GET /tienda/configuracion`, `GET /tienda/alquileres/catalogo`, `POST /tienda/alquileres/reservar`, `GET /tienda/alquileres/consultar` | `catalogo`, `cargandoCatalogo`, `configPublica`, `paquetesAlquiler`, `cargandoAlquileres`, `carrito`, `carritoAbierto`, `porcentajeImpuesto` (default `0`), `ordenReciente`, `boletasLocales` | Portal público (`TIENDA_CONFIG_PUBLICA_DEFAULT` centralizado en `tienda.model.ts`, `Idempotency-Key`, caché local de boletas/orden con TTL de 24h y `limpiarBoletosLocales()`). |
| `AlquilerAdminService` | `GET/POST/PUT/PATCH /admin/alquileres/paquetes`, `GET/PATCH /admin/alquileres/reservas` | — | Administración unificada de paquetes de alquiler y reservas de fiestas desde `/admin/configuracion`. |
| `AdminNotificacionesService` | *(Agrega `ReporteAtraccionService.listar()` + `AlquilerAdminService.listarReservas('PENDIENTE')`)* | `notificaciones`, `cargando`, `error`, `leidasIds`, `totalNoLeidas`, `hasUnread`, `totalNovedades`, `totalAlquileres` | Centro de notificaciones con `Subject + switchMap` (`cargar()` cancela peticiones solapadas, `limpiarEstado()` en logout) y pausa de polling mientras `document.hidden`. |

---

## 4. Mapa de Componentes por Feature (`src/app/features/` y `shared/`)
- **`features/tienda/`:**
  - `pages/landing/tienda-landing.component.ts`: Cara comercial y pública (`/`), con logo oficial (`/images/logo-territorio.webp`), horarios/ubicación reales, franja superior simplificada (horario y ubicación sin badge de cupos), configurador express en el hero, delegado de vitrina (`TiendaCatalogoGridComponent`), vitrina de alquiler (`TiendaAlquilerFiestasComponent`) y pie/promos/FAQs (`TiendaFaqFooterComponent`).
  - `components/tienda-catalogo-grid/tienda-catalogo-grid.component.ts`: Grilla interactiva de atracciones con imágenes reales `.webp` (`imagenes-parque.util.ts`), filtros por categoría/edad, selector rápido de tarifas y stepper de cantidad.
  - `components/tienda-alquiler-fiestas/tienda-alquiler-fiestas.component.ts` y `components/alquiler-reserva-modal/alquiler-reserva-modal.component.ts`: Catálogo interactivo de Alquiler para Fiestas (con `DestroyRef`/`takeUntilDestroyed`, feedback de errores vía `NotificationService`, indicador "Pago pendiente de confirmación" cuando `montoPagado === 0 && modalidadPago !== 'POR_COTIZAR'`, consulta por código+documento, selección de municipio del Quindío y anticipo/pago total o solicitud bajo cotización).
  - `components/tienda-faq-footer/tienda-faq-footer.component.ts`: Pasos "Cómo Funciona", banner Miércoles 2x1 y Mall de Comidas (`promo-miercoles-2x1.webp`), acordeón FAQ (incluye clima al aire libre y 2x1 punto físico), ubicación dinámica (`Frente al Estadio Centenario`) y footer con redes reales.
  - `pages/mis-boletos/mis-boletos.component.ts`: Visualizador, comprobante imprimible (`factura-compra-online`) con desglose de totales/aviso de aforo lleno y buscador 2FA (cédula + correo/código de orden) con badges de ingreso aproximado, formato de modalidad sin unidades duplicadas y código QR ampliable y soporte visual `PENDIENTE` vía `estadoVenta`/`ordenPendiente()`.
  - `components/normas-modal/normas-modal.component.ts`: Modal accesible de normas de seguridad, aforo, requisitos de medias antideslizantes, acompañamiento y tarifas activas por atracción.
  - `components/modalidad-modal/modalidad-modal.component.ts`: Diálogo de selección de tarifas (input `atraccion` reactivo vía signal y cálculo consistente de `MINUTO_BASE`) y datos de menor con validación de edad en tiempo real.
  - `components/carrito-drawer/carrito-drawer.component.ts`: Panel lateral de cesta con bloqueo de cierre durante `guardandoCompra()`, catálogo indexado O(1) (`mapaCatalogo`), validación de menor, DTO limpio sin campos legacy, honeypot y notificaciones vía `NotificationService`.
  - `components/pasarela-modal/pasarela-modal.component.ts`: Simulador de pagos (Nequi, PSE, Tarjeta) con `datosPagoValidos` reactivo basado en signals (incluye expiración `MM/YY` y `totalPagar > 0`), bloqueo de cierre y limpieza en `ngOnDestroy`.
- **`features/auth/pages/`:** `login`, `forgot-password`, `reset-password`, `unauthorized`.
- **`features/taquilla/`:**
  - `pages/apertura/apertura.component.ts`: Pantalla de apertura de turno de caja antes de entrar al POS.
  - `pages/pos/pos.component.ts` (`TaquillaPosComponent`): Pantalla principal de taquilla. Coordina catálogo, carrito (`pos-cart`), búsqueda de cliente/menores (`afterNextRender` para foco, cooldown 60s), cobro **confirmado por backend** antes de encolar/limpiar carrito/imprimir (`sincronizarVentaBackend` -> `registrarOrdenEnCola`), `<app-cola-emision-panel>` y cierre de caja.
  - `components/`:
    - `catalogo-atracciones`: Tarjetas de atracciones con view-model reactivo (`atraccionesViewModel`), tarifas, cupos en vivo, operario asignado y sobreventa con hora de ingreso estimada (`AHORA` o diferida vía `pos.util.ts`).
    - `pos-cart`: Carrito de compras con asignación de menor, medio de pago integrado, vueltas y cálculo en vivo de IVA incluido (default `0%`, `track claveLinea`).
    - `cola-emision-panel`: Panel lateral de cola de impresión física, selector 58mm/80mm y carrusel QR por orden.
    - `menores-chips`: Búsqueda por cédula y selección rápida de menores (`afterNextRender`, `getClaveMenor`).
    - `apertura-caja-modal` y `arqueo-caja-modal`: Conteo físico por denominación de billetes/monedas (`formatearCOP` compartido vía `pos.util.ts`) y cierre ciego.
    - `consulta-tickets` y `reimpresion-modal`: Búsqueda de boletas emitidas y reimpresión con motivo obligatorio.
- **`features/operario/`:**
  - `pages/seleccion/seleccion.component.ts` (`OperarioSeleccionComponent`): Contenedor operativo que muestra la estación asignada, el escáner QR y la cola activa; desvincula la estación confirmada al cerrar sesión.
  - `components/`: `seleccion-atraccion` (espera confirmación del backend antes de emitir `estacionConfirmada`), `scanner-qr` (cámara en vivo con fallback tolerante + fallback de captura con foto nativa móvil para entornos HTTP/insecure context + entrada manual + autorización de sobreaforo contra backend con señal `autorizandoSupervisor`), `resultado-validacion`, `cola-usuarios` (tarjetas ordenadas por urgencia), `cronometro` (temporizador regresivo con semáforo y pausas), `modo-evento` (contador de caídas/intentos y cronómetro de ronda).
- **`features/admin/`:**
  - `layout/admin-layout`: Sidebar de navegación administrativa, centro de notificaciones con campana (`AdminNotificacionesService`, badge de no leídas, filtros/lectura), header con usuario actual y `<router-outlet>`.
  - `pages/`: `dashboard` (KPIs reales desde `evolucionMensual` y `consultarTurnosConciliacion`, `CopCurrencyPipe`, enlace a `/admin/turnos` y aforo en vivo vía WS), `atracciones` (+ `atraccion-form`, `CopCurrencyPipe`, cálculo unificado `obtenerPrecioBase` en tarjetas/tabla, badge `"Operario asignado"` en tabla y modal de alta prioridad rose con `"Confirmar y bloquear ingresos"` cuando hay operario u ocupación activa), `asignaciones`, `colaboradores` (+ `colaborador-form`), `turnos` (historial y conciliación con `CopCurrencyPipe` y fecha local vía `date.util.ts`), `reportes` (tablas, gráficos, exportación CSV/PDF y rango local vía `date.util.ts`), `auditoria` (+ `components/ticket-timeline`, `date.util.ts` en CSV, integrado con `ReportesAtraccionPanelComponent` en pestaña 'Novedades y Daños' con badge dinámico evitando carga duplicada con `?tab=novedades`, y guarda anti-doble-clic `actualizandoId`/manejo de errores/`reportesVista` `computed` en el panel y exportación CSV), `configuracion` (soporta query params `?tab` y `?subtab=reservas|paquetes`, pestañas `Información del Parque` y `Tienda Online y Alquileres` con `TiendaAdminPanelComponent`, refresco de notificaciones al actualizar reservas, preserva `pieTicketLegal`, `setPorcentajeImpuesto(0)` desactiva `aplicaImpuesto` + `ticket-preview`).
- **`shared/` y `core/utils/`:**
  - `shared/pipes/cop-currency.pipe.ts` (`CopCurrencyPipe`, pipe `cop` usado en `atracciones`, `dashboard`, `turnos`, `ticket-print-template` y modales de POS), `shared/directives/` (`dialog-a11y.directive.ts` con `DialogA11yDirective` y `reveal-on-scroll.directive.ts` con `RevealOnScrollDirective`), `core/utils/pos.util.ts` (`getClaveMenor`, `formatearCOP`, `esIngresoDiferido`, `obtenerIngresoTexto`), `core/utils/tienda.util.ts` (`calcularPrecioDesde`, `esAtraccionPorTiempo`, `esAtraccionPorCaidas`, `obtenerTarifaSeleccionadaAtraccion`, `cardColorClass`) y `core/utils/imagenes-parque.util.ts` (`resolverImagenAtraccion`, `resolverImagenPaqueteAlquiler`, `LOGO_PARQUE_URL`, `PROMO_MIERCOLES_URL`).
  - `shared/components/`: `qr-viewer`, `ticket-print-template` (58/80mm, `soloFactura`, IVA incluido configurable), `toast-notification`.

---

## 5. Guía Rápida: "¿Dónde tocar para...?"
| Tarea en Frontend | Archivos exactos a consultar/editar |
| :--- | :--- |
| Cambiar el flujo de cobro, carrito o emisión de tickets en POS | `features/taquilla/pages/pos/pos.component.ts`, `core/services/cola-emision.service.ts`, `features/taquilla/components/pos-cart/`, `features/taquilla/components/cola-emision-panel/` |
| Modificar apertura, conteo de billetes o cierre ciego de caja | `core/services/caja.service.ts`, `features/taquilla/components/arqueo-caja-modal/arqueo-caja-modal.component.ts` |
| Ajustar diseño de tirilla impresa o vista previa de ticket | `shared/components/ticket-print-template/ticket-print-template.component.ts`, `core/services/print.service.ts`, `features/admin/pages/configuracion/ticket-preview.component.ts` |
| Tocar escaneo QR, cronómetro de juego o contador de caídas | `core/services/operacion.service.ts`, `features/operario/components/scanner-qr/`, `cronometro/`, `modo-evento/` |
| Ajustar reportes financieros, gráficas o auditoría | `core/services/reporte.service.ts`, `core/services/auditoria.service.ts`, `features/admin/pages/reportes/`, `features/admin/pages/auditoria/` |
| Configurar proxy dev hacia backend local | `proxy.conf.json`, `angular.json`, `src/environments/environment.development.ts` |
| Ejecutar pruebas unitarias | `npm test` (o `npx vitest run src/app/ruta/archivo.spec.ts`) |

## 6. Hardening Infraestructura y Correcciones P0/P1/P2 (2026-12-01)
- **Infraestructura Web / Docker (`nginx.conf`, `nginx-security-headers.conf`, `nginx.lan.conf`, `docker-entrypoint.sh`, `Dockerfile`, `src/index.html`):** `:80` redirige a `https://$host$request_uri` (sin `$http_host`); `:443` aplica TLSv1.2/TLSv1.3 moderno, HSTS, `server_tokens off`, `Permissions-Policy "camera=(self)..."` para el escáner QR y CSP estricta sin `unsafe-inline` en `script-src` (eliminado `onload` inline en `index.html`) incluidos también en cada `location` con `add_header`. Certificados autogenerados en arranque en `docker-entrypoint.sh` (o perfil opcional `NGINX_PROFILE=lan` HTTP).
- **Correcciones Funcionales/UI:** `AtraccionFormComponent` encadena guardado de atracción + tarifas con `switchMap` y propaga errores antes de cerrar; `OperacionOfflineSyncService` preserva acciones diferidas si falla `INICIAR_SESION` offline (`status === 0`) y resetea lock en `finalize`; `TiendaAdminPanelComponent` cancela filtros previos con `switchMap`, limpia `edicionesReserva`, admite `precio = 0` y agrega `appDialogA11y`; `MisBoletosComponent` usa `takeUntilDestroyed` e incluye botón para limpiar boletas del dispositivo; `ResetPasswordComponent` remueve `?token=` de la URL con `replaceUrl: true`; `ScannerQrComponent`/`OperacionService` soportan `correoSupervisor` opcional en sobreaforo; `ConfiguracionComponent` valida URL HTTPS de Google Maps; `AuditoriaComponent` usa `LoggerService`; `AlquilerReservaModalComponent` maneja rechazo de `navigator.clipboard.writeText`.
