package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface AlquilerService {
    TiendaConfigPublicaDTO obtenerConfiguracionPublica();
    List<PaqueteAlquilerDTO> obtenerCatalogoPublico();
    ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request);
    ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request, String idempotencyKey);
    ReservaAlquilerResponseDTO consultarReservaPublica(String codigoReserva, String documento);

    List<PaqueteAlquilerDTO> listarTodosPaquetes();
    Page<PaqueteAlquilerDTO> listarTodosPaquetesPaginado(Pageable pageable);
    PaqueteAlquilerDTO crearPaquete(PaqueteAlquilerRequestDTO request);
    PaqueteAlquilerDTO actualizarPaquete(Long id, PaqueteAlquilerRequestDTO request);
    PaqueteAlquilerDTO cambiarEstadoPaquete(Long id, boolean activo);

    List<ReservaAlquilerResponseDTO> listarReservas(EstadoReservaAlquiler estado);
    Page<ReservaAlquilerResponseDTO> listarReservasPaginado(EstadoReservaAlquiler estado, Pageable pageable);
    ReservaAlquilerResponseDTO actualizarReservaAdmin(Long id, ReservaAlquilerAdminUpdateDTO request);
}
