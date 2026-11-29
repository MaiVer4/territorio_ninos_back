package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.tienda.*;
import com.software.territoriodeninos.util.EstadoReservaAlquiler;

import java.util.List;

public interface AlquilerService {
    TiendaConfigPublicaDTO obtenerConfiguracionPublica();
    List<PaqueteAlquilerDTO> obtenerCatalogoPublico();
    ReservaAlquilerResponseDTO crearReservaPublica(ReservaAlquilerRequestDTO request);
    ReservaAlquilerResponseDTO consultarReservaPublica(String codigoReserva, String documento);

    List<PaqueteAlquilerDTO> listarTodosPaquetes();
    PaqueteAlquilerDTO crearPaquete(PaqueteAlquilerRequestDTO request);
    PaqueteAlquilerDTO actualizarPaquete(Long id, PaqueteAlquilerRequestDTO request);
    PaqueteAlquilerDTO cambiarEstadoPaquete(Long id, boolean activo);

    List<ReservaAlquilerResponseDTO> listarReservas(EstadoReservaAlquiler estado);
    ReservaAlquilerResponseDTO actualizarReservaAdmin(Long id, ReservaAlquilerAdminUpdateDTO request);
}
