package com.software.territoriodeninos.config;

import com.software.territoriodeninos.exception.TokenInvalidoException;
import com.software.territoriodeninos.security.JwtUtil;
import com.software.territoriodeninos.security.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebSocketConfigTest - Pruebas de seguridad STOMP (Autenticación y Autorización de Tópicos)")
class WebSocketConfigTest {

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private TokenBlacklistService tokenBlacklistService;

    @Mock
    private MessageChannel messageChannel;

    private WebSocketConfig webSocketConfig;
    private ChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        webSocketConfig = new WebSocketConfig(jwtUtil, tokenBlacklistService);
        ChannelRegistration registration = mock(ChannelRegistration.class);
        ArgumentCaptor<ChannelInterceptor> captor = ArgumentCaptor.forClass(ChannelInterceptor.class);
        when(registration.interceptors(captor.capture())).thenReturn(registration);

        webSocketConfig.configureClientInboundChannel(registration);
        interceptor = captor.getValue();
    }

    @Test
    @DisplayName("CONNECT sin encabezado Authorization debe ser rechazado")
    void testConnect_SinAuthorization_LanzaExcepcion() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        TokenInvalidoException ex = assertThrows(TokenInvalidoException.class, () ->
                interceptor.preSend(message, messageChannel)
        );
        assertTrue(ex.getMessage().contains("Encabezado de autorización ausente o inválido"));
    }

    @Test
    @DisplayName("CONNECT con token revocado debe ser rechazado")
    void testConnect_TokenRevocado_LanzaExcepcion() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setNativeHeader("Authorization", "Bearer token-revocado");
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        when(jwtUtil.extraerTokenDelHeader("Bearer token-revocado")).thenReturn("token-revocado");
        when(tokenBlacklistService.estaRevocado("token-revocado")).thenReturn(true);

        TokenInvalidoException ex = assertThrows(TokenInvalidoException.class, () ->
                interceptor.preSend(message, messageChannel)
        );
        assertTrue(ex.getMessage().contains("Sesión WebSocket revocada"));
    }

    @Test
    @DisplayName("CONNECT con token válido autentica correctamente al usuario")
    void testConnect_TokenValido_AutenticaUsuario() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setLeaveMutable(true);
        accessor.setNativeHeader("Authorization", "Bearer token-valido");
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("operario@parque.com");
        when(claims.getIssuedAt()).thenReturn(new Date());
        when(claims.get("rol")).thenReturn("OPERARIO");

        when(jwtUtil.extraerTokenDelHeader("Bearer token-valido")).thenReturn("token-valido");
        when(tokenBlacklistService.estaRevocado("token-valido")).thenReturn(false);
        when(jwtUtil.extraerClaims("token-valido")).thenReturn(claims);
        when(tokenBlacklistService.esSesionUsuarioRevocada(eq("operario@parque.com"), any())).thenReturn(false);

        Message<?> result = interceptor.preSend(message, messageChannel);
        assertNotNull(result);

        StompHeaderAccessor resultAccessor = StompHeaderAccessor.wrap(result);
        assertNotNull(resultAccessor.getUser());
        assertEquals("operario@parque.com", resultAccessor.getUser().getName());
    }

    @Test
    @DisplayName("SUBSCRIBE a /topic/admin/** por rol no administrador debe ser denegado")
    void testSubscribe_CanalAdminSinRolAdmin_DeniegaAcceso() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/admin/alertas");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                "taquillero@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_TAQUILLERO"))
        ));
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        TokenInvalidoException ex = assertThrows(TokenInvalidoException.class, () ->
                interceptor.preSend(message, messageChannel)
        );
        assertTrue(ex.getMessage().contains("requiere rol ADMINISTRADOR"));
    }

    @Test
    @DisplayName("SUBSCRIBE a /topic/atraccion/** por rol no autorizado debe ser denegado")
    void testSubscribe_CanalAtraccionSinRolAdecuado_DeniegaAcceso() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/atraccion/5");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                "taquillero@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_TAQUILLERO"))
        ));
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        TokenInvalidoException ex = assertThrows(TokenInvalidoException.class, () ->
                interceptor.preSend(message, messageChannel)
        );
        assertTrue(ex.getMessage().contains("requiere rol OPERARIO, COORDINADOR o ADMINISTRADOR"));
    }

    @Test
    @DisplayName("SUBSCRIBE a /topic/atraccion/** por rol COORDINADOR es permitido")
    void testSubscribe_CanalAtraccionConRolCoordinador_Permitido() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/atraccion/5");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                "coord@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_COORDINADOR"))
        ));
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        assertNotNull(interceptor.preSend(message, messageChannel));
    }

    @Test
    @DisplayName("SUBSCRIBE a /topic/admin/** por rol ADMINISTRADOR es permitido")
    void testSubscribe_CanalAdminConRolAdmin_Permitido() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/admin/alertas");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                "admin@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))
        ));
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        Message<?> result = interceptor.preSend(message, messageChannel);
        assertNotNull(result);
    }

    @Test
    @DisplayName("SUBSCRIBE con comodines (/topic/** o /topic/*/*) y destinos desconocidos debe ser denegado (deny-by-default)")
    void testSubscribe_ComodinesYDestinosDesconocidos_DeniegaAcceso() {
        for (String destino : List.of("/topic/**", "/topic/*/*", "/topic/atraccion/*", "/topic/desconocido/1")) {
            StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
            accessor.setDestination(destino);
            accessor.setUser(new UsernamePasswordAuthenticationToken(
                    "admin@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))
            ));
            Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
            assertThrows(TokenInvalidoException.class, () -> interceptor.preSend(message, messageChannel),
                    "Debió rechazar destino: " + destino);
        }
    }

    @Test
    @DisplayName("SUBSCRIBE a /topic/atraccion/{id} por OPERARIO sin asignación activa en esa estación debe ser denegado")
    void testSubscribe_OperarioSinAsignacionActivaEnAtraccion_DeniegaAcceso() {
        com.software.territoriodeninos.repository.AsignacionOperarioRepository asignacionRepo =
                mock(com.software.territoriodeninos.repository.AsignacionOperarioRepository.class);
        when(asignacionRepo.existsActivaByOperarioCorreoAndAtraccionId("operario@parque.com", 9L))
                .thenReturn(false);

        WebSocketConfig configConRepo = new WebSocketConfig(jwtUtil, tokenBlacklistService, asignacionRepo, null);
        ChannelRegistration reg = mock(ChannelRegistration.class);
        ArgumentCaptor<ChannelInterceptor> captor = ArgumentCaptor.forClass(ChannelInterceptor.class);
        when(reg.interceptors(captor.capture())).thenReturn(reg);
        configConRepo.configureClientInboundChannel(reg);
        ChannelInterceptor interceptorConRepo = captor.getValue();

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination("/topic/atraccion/9");
        accessor.setUser(new UsernamePasswordAuthenticationToken(
                "operario@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_OPERARIO"))
        ));
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        assertThrows(TokenInvalidoException.class, () -> interceptorConRepo.preSend(message, messageChannel));
    }

    @Test
    @DisplayName("SEND desde cliente STOMP es bloqueado y token revocado en sesión rechaza SUBSCRIBE")
    void testSendBloqueado_Y_SesionRevocadaRechazaSubscribe() {
        StompHeaderAccessor sendAccessor = StompHeaderAccessor.create(StompCommand.SEND);
        sendAccessor.setDestination("/app/algo");
        sendAccessor.setUser(new UsernamePasswordAuthenticationToken(
                "admin@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))
        ));
        Message<?> sendMsg = MessageBuilder.createMessage(new byte[0], sendAccessor.getMessageHeaders());
        assertThrows(TokenInvalidoException.class, () -> interceptor.preSend(sendMsg, messageChannel));

        StompHeaderAccessor subAccessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        subAccessor.setDestination("/topic/admin/dashboard");
        subAccessor.setSessionAttributes(new java.util.HashMap<>(java.util.Map.of("ws_token_hash", "hash-revocado")));
        subAccessor.setUser(new UsernamePasswordAuthenticationToken(
                "admin@parque.com", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"))
        ));
        when(tokenBlacklistService.estaRevocadoPorHash("hash-revocado")).thenReturn(true);
        Message<?> subMsg = MessageBuilder.createMessage(new byte[0], subAccessor.getMessageHeaders());
        assertThrows(TokenInvalidoException.class, () -> interceptor.preSend(subMsg, messageChannel));
    }
}
