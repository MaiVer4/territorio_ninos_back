package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.tienda.CatalogoAtraccionOnlineDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineRequestDTO;
import com.software.territoriodeninos.dto.tienda.CompraOnlineResponseDTO;
import com.software.territoriodeninos.dto.tienda.TicketOnlineDTO;
import com.software.territoriodeninos.dto.tienda.WebhookPagoTiendaResponseDTO;

import java.util.List;

public interface TiendaService {

    List<CatalogoAtraccionOnlineDTO> obtenerCatalogoPublico();

    default CompraOnlineResponseDTO procesarCompraOnline(CompraOnlineRequestDTO request) {
        return procesarCompraOnline(request, null);
    }

    CompraOnlineResponseDTO procesarCompraOnline(CompraOnlineRequestDTO request, String idempotencyKey);

    default WebhookPagoTiendaResponseDTO confirmarPagoWebhook(String rawPayload, String signatureHeader) {
        return confirmarPagoWebhook(rawPayload, signatureHeader, null);
    }

    WebhookPagoTiendaResponseDTO confirmarPagoWebhook(String rawPayload, String signatureHeader, String timestampHeader);

    default List<TicketOnlineDTO> consultarBoletosActivos(String documento, String correo) {
        return consultarBoletosActivos(documento, correo, null);
    }

    List<TicketOnlineDTO> consultarBoletosActivos(String documento, String correo, String codigoOrden);
}
