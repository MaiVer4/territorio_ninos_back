package com.software.territoriodeninos.controller;

import com.software.territoriodeninos.dto.tienda.CatalogoAtraccionOnlineDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineRequestDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineResponseDTO;
import com.software.territoriodeninos.dto.tienda.PaqueteAlquilerDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerRequestDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerResponseDTO;
import com.software.territoriodeninos.dto.tienda.TicketOnlineDTO;
import com.software.territoriodeninos.dto.tienda.TiendaConfigPublicaDTO;
import com.software.territoriodeninos.security.TiendaRateLimitService;
import com.software.territoriodeninos.service.AlquilerService;
import com.software.territoriodeninos.service.TiendaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tienda")
@RequiredArgsConstructor
@Tag(name = "Tienda Pública", description = "Endpoints públicos para compra de boletos en línea y consulta por acudientes")
public class TiendaPublicaController {

    private final TiendaService tiendaService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private AlquilerService alquilerService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TiendaRateLimitService rateLimitService;

    @GetMapping("/catalogo")
    @Operation(summary = "Obtener catálogo público de atracciones y tarifas para compra online")
    public ResponseEntity<List<CatalogoAtraccionOnlineDTO>> obtenerCatalogo() {
        return ResponseEntity.ok(tiendaService.obtenerCatalogoPublico());
    }

    @PostMapping("/comprar")
    @Operation(summary = "Procesar compra online de boletos por acudiente invitado (Guest Checkout)")
    public ResponseEntity<CompraOnlineResponseDTO> comprarBoletos(
            @Valid @RequestBody CompraOnlineRequestDTO request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest
    ) {
        if (rateLimitService != null) {
            rateLimitService.verificarLimiteCompra(httpRequest != null ? httpRequest.getRemoteAddr() : null, request.documento());
        }
        CompraOnlineResponseDTO response = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? tiendaService.procesarCompraOnline(request, idempotencyKey)
                : tiendaService.procesarCompraOnline(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/pagos/webhook")
    @Operation(summary = "Confirmar pago pendiente desde pasarela externa mediante firma HMAC-SHA256")
    public ResponseEntity<CompraOnlineResponseDTO> confirmarPagoWebhook(
            @RequestBody String rawPayload,
            @RequestHeader(value = "X-Webhook-Signature", required = false) String signatureHeader
    ) {
        return ResponseEntity.ok(tiendaService.confirmarPagoWebhook(rawPayload, signatureHeader));
    }

    @GetMapping("/mis-boletos")
    @Operation(summary = "Consultar boletos activos del día por documento y correo o código de orden del acudiente")
    public ResponseEntity<List<TicketOnlineDTO>> consultarBoletos(
            @RequestParam(required = false) String documento,
            @RequestParam(required = false) String correo,
            @RequestParam(required = false) String codigoOrden,
            @RequestParam(required = false) String identificador,
            HttpServletRequest httpRequest
    ) {
        if (rateLimitService != null) {
            rateLimitService.verificarLimiteConsultaBoletos(httpRequest != null ? httpRequest.getRemoteAddr() : null);
        }
        String doc = (documento != null && !documento.isBlank()) ? documento : identificador;
        if (doc == null || doc.isBlank()) {
            throw new IllegalArgumentException("El número de documento es obligatorio");
        }
        boolean tieneCorreo = correo != null && !correo.isBlank();
        boolean tieneOrden = codigoOrden != null && !codigoOrden.isBlank();
        if (!tieneCorreo && !tieneOrden) {
            throw new IllegalArgumentException("Debe proporcionar el correo electrónico o el código de orden para verificar la titularidad");
        }
        return ResponseEntity.ok(tiendaService.consultarBoletosActivos(doc, correo, codigoOrden));
    }

    @GetMapping("/configuracion")
    @Operation(summary = "Obtener información pública del parque, horarios, redes y promoción vigente")
    public ResponseEntity<TiendaConfigPublicaDTO> obtenerConfiguracionPublica() {
        return ResponseEntity.ok(alquilerService.obtenerConfiguracionPublica());
    }

    @GetMapping("/alquileres/catalogo")
    @Operation(summary = "Obtener catálogo público de paquetes de alquiler para fiestas")
    public ResponseEntity<List<PaqueteAlquilerDTO>> obtenerCatalogoAlquileres() {
        return ResponseEntity.ok(alquilerService.obtenerCatalogoPublico());
    }

    @PostMapping("/alquileres/reservar")
    @Operation(summary = "Crear reserva o solicitud de cotización de alquiler para fiestas")
    public ResponseEntity<ReservaAlquilerResponseDTO> crearReservaAlquiler(
            @Valid @RequestBody ReservaAlquilerRequestDTO request,
            HttpServletRequest httpRequest
    ) {
        if (rateLimitService != null) {
            rateLimitService.verificarLimiteCompra(
                    httpRequest != null ? httpRequest.getRemoteAddr() : null,
                    request.documentoCliente()
            );
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(alquilerService.crearReservaPublica(request));
    }

    @GetMapping("/alquileres/consultar")
    @Operation(summary = "Consultar reserva de alquiler por código de reserva y documento del cliente")
    public ResponseEntity<ReservaAlquilerResponseDTO> consultarReservaAlquiler(
            @RequestParam String codigoReserva,
            @RequestParam String documento,
            HttpServletRequest httpRequest
    ) {
        if (rateLimitService != null) {
            rateLimitService.verificarLimiteConsultaBoletos(httpRequest != null ? httpRequest.getRemoteAddr() : null);
        }
        return ResponseEntity.ok(alquilerService.consultarReservaPublica(codigoReserva, documento));
    }
}
