package com.software.territoriodeninos.controller;

import com.software.territoriodeninos.dto.tienda.PaqueteAlquilerDTO;
import com.software.territoriodeninos.dto.tienda.PaqueteAlquilerRequestDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerAdminUpdateDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerResponseDTO;
import com.software.territoriodeninos.service.AlquilerService;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/alquileres")
@PreAuthorize("hasRole('ADMINISTRADOR')")
@RequiredArgsConstructor
@Tag(name = "Administración Tienda y Alquileres", description = "Gestión administrativa de paquetes de alquiler y reservas online")
public class AlquilerAdminController {

    private final AlquilerService alquilerService;

    @GetMapping("/paquetes")
    @Operation(summary = "Listar todos los paquetes de alquiler (activos e inactivos)")
    public ResponseEntity<List<PaqueteAlquilerDTO>> listarPaquetes() {
        return ResponseEntity.ok(alquilerService.listarTodosPaquetes());
    }

    @PostMapping("/paquetes")
    @Operation(summary = "Crear nuevo paquete de alquiler para fiestas")
    public ResponseEntity<PaqueteAlquilerDTO> crearPaquete(@Valid @RequestBody PaqueteAlquilerRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(alquilerService.crearPaquete(request));
    }

    @PutMapping("/paquetes/{id}")
    @Operation(summary = "Actualizar un paquete de alquiler existente")
    public ResponseEntity<PaqueteAlquilerDTO> actualizarPaquete(
            @PathVariable Long id,
            @Valid @RequestBody PaqueteAlquilerRequestDTO request
    ) {
        return ResponseEntity.ok(alquilerService.actualizarPaquete(id, request));
    }

    @PatchMapping("/paquetes/{id}/activo")
    @Operation(summary = "Activar o desactivar un paquete de alquiler")
    public ResponseEntity<PaqueteAlquilerDTO> cambiarEstadoPaquete(
            @PathVariable Long id,
            @RequestParam boolean activo
    ) {
        return ResponseEntity.ok(alquilerService.cambiarEstadoPaquete(id, activo));
    }

    @GetMapping("/reservas")
    @Operation(summary = "Listar reservas de alquiler con filtro opcional por estado")
    public ResponseEntity<List<ReservaAlquilerResponseDTO>> listarReservas(
            @RequestParam(required = false) EstadoReservaAlquiler estado
    ) {
        return ResponseEntity.ok(alquilerService.listarReservas(estado));
    }

    @PatchMapping("/reservas/{id}")
    @Operation(summary = "Actualizar estado, valores cotizados o notas de una reserva")
    public ResponseEntity<ReservaAlquilerResponseDTO> actualizarReserva(
            @PathVariable Long id,
            @Valid @RequestBody ReservaAlquilerAdminUpdateDTO request
    ) {
        return ResponseEntity.ok(alquilerService.actualizarReservaAdmin(id, request));
    }
}
