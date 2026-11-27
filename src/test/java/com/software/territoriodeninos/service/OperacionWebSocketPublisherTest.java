package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ColaAtraccionResponseDTO;
import com.software.territoriodeninos.dto.DashboardTelemetriaEvent;
import com.software.territoriodeninos.dto.OperacionWebSocketEvent;
import com.software.territoriodeninos.dto.SesionJuegoResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("OperacionWebSocketPublisherTest - Validación de aislamiento PII en canales STOMP")
class OperacionWebSocketPublisherTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    private OperacionWebSocketPublisher publisher;

    @Test
    @DisplayName("publicarNuevoIngreso envía evento completo a /topic/atraccion/{id} y telemetría SIN PII a /topic/admin/dashboard")
    void publicarNuevoIngreso_OmitePiiEnDashboard() {
        SesionJuegoResponseDTO sesionConPii = new SesionJuegoResponseDTO(
                10L, UUID.randomUUID(), 5L, "Castillo",
                99L, "Sofía Menor", 6,
                "Carlos Acudiente", "3109998877", "1094888777",
                "Operario Ana", "ana@parque.com",
                LocalDateTime.now(), LocalDateTime.now().plusMinutes(15),
                900, 900, null, null, "EN_CURSO", 0, null, null, false, false
        );
        ColaAtraccionResponseDTO cola = new ColaAtraccionResponseDTO(
                5L, "Castillo", 20, 4, 16, List.of(sesionConPii), LocalDateTime.now()
        );

        publisher.publicarNuevoIngreso(5L, sesionConPii, cola);

        verify(messagingTemplate).convertAndSend(eq("/topic/atraccion/5"), org.mockito.ArgumentMatchers.any(OperacionWebSocketEvent.class));

        ArgumentCaptor<Object> dashCaptor = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/topic/admin/dashboard"), dashCaptor.capture());

        assertInstanceOf(DashboardTelemetriaEvent.class, dashCaptor.getValue());
        DashboardTelemetriaEvent dashEvent = (DashboardTelemetriaEvent) dashCaptor.getValue();
        assertEquals("NUEVO_INGRESO", dashEvent.tipo());
        assertEquals(5L, dashEvent.atraccionId());
        assertEquals(4, dashEvent.ninosActivos());
        assertEquals(20, dashEvent.capacidadMaxima());
        assertEquals("Operario Ana", dashEvent.operarioNombre());
    }
}
