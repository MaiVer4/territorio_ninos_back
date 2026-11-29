package com.software.territoriodeninos.controller;

import com.software.territoriodeninos.dto.tienda.PaqueteAlquilerDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerRequestDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerResponseDTO;
import com.software.territoriodeninos.dto.tienda.TiendaConfigPublicaDTO;
import com.software.territoriodeninos.security.TiendaRateLimitService;
import com.software.territoriodeninos.service.AlquilerService;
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
@Tag(name = "Alquileres Públicos", description = "Endpoints públicos para catálogo, configuración, reserva y consulta de alquileres de fiestas")
public class AlquilerPublicoController {

    private final AlquilerService alquilerService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private TiendaRateLimitService rateLimitService;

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
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest
    ) {
        if (rateLimitService != null) {
            rateLimitService.verificarLimiteCompra(
                    httpRequest != null ? httpRequest.getRemoteAddr() : null,
                    request.documentoCliente()
            );
        }
        ReservaAlquilerResponseDTO response = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? alquilerService.crearReservaPublica(request, idempotencyKey)
                : alquilerService.crearReservaPublica(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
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
