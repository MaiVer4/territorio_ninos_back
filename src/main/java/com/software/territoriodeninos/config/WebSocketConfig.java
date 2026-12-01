package com.software.territoriodeninos.config;

import com.software.territoriodeninos.exception.TokenInvalidoException;
import com.software.territoriodeninos.repository.AsignacionOperarioRepository;
import com.software.territoriodeninos.security.JwtUtil;
import com.software.territoriodeninos.security.TokenBlacklistService;
import com.software.territoriodeninos.security.WebSocketSessionRegistry;
import com.software.territoriodeninos.util.HashUtil;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.security.Principal;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final String ATTR_TOKEN_HASH = "ws_token_hash";
    private static final String ATTR_TOKEN_EXPIRES_AT = "ws_token_expires_at";
    private static final String ATTR_TOKEN_ISSUED_AT = "ws_token_issued_at";
    private static final Pattern TOPIC_ATRACCION_PATTERN = Pattern.compile("^/topic/atraccion/([0-9]+)$");

    private final JwtUtil jwtUtil;
    private final TokenBlacklistService tokenBlacklistService;
    private final AsignacionOperarioRepository asignacionOperarioRepository;
    private final CorsOriginsResolver corsOriginsResolver;
    private WebSocketSessionRegistry webSocketSessionRegistry;

    @Autowired(required = false)
    public void setWebSocketSessionRegistry(WebSocketSessionRegistry webSocketSessionRegistry) {
        this.webSocketSessionRegistry = webSocketSessionRegistry;
    }

    @Autowired
    public WebSocketConfig(
            JwtUtil jwtUtil,
            TokenBlacklistService tokenBlacklistService,
            @Autowired(required = false) AsignacionOperarioRepository asignacionOperarioRepository,
            @Autowired(required = false) CorsOriginsResolver corsOriginsResolver
    ) {
        this.jwtUtil = jwtUtil;
        this.tokenBlacklistService = tokenBlacklistService;
        this.asignacionOperarioRepository = asignacionOperarioRepository;
        this.corsOriginsResolver = corsOriginsResolver;
    }

    public WebSocketConfig(JwtUtil jwtUtil, TokenBlacklistService tokenBlacklistService) {
        this(jwtUtil, tokenBlacklistService, null, null);
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] patterns = corsOriginsResolver != null
                ? corsOriginsResolver.resolveOriginPatterns().toArray(String[]::new)
                : new String[]{"http://localhost:4200"};

        registry.addEndpoint("/ws-operacion")
                .setAllowedOriginPatterns(patterns)
                .withSockJS();
        registry.addEndpoint("/ws-operacion")
                .setAllowedOriginPatterns(patterns);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory((WebSocketHandler delegate) -> new WebSocketHandlerDecorator(delegate) {
            @Override
            public void afterConnectionEstablished(@NonNull WebSocketSession session) throws Exception {
                if (webSocketSessionRegistry != null) {
                    webSocketSessionRegistry.registrarTransporte(session);
                }
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(@NonNull WebSocketSession session, @NonNull CloseStatus closeStatus) throws Exception {
                if (webSocketSessionRegistry != null) {
                    webSocketSessionRegistry.removerSesion(session.getId());
                }
                super.afterConnectionClosed(session, closeStatus);
            }
        });
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null) {
                    return message;
                }

                StompCommand command = accessor.getCommand();
                if (StompCommand.CONNECT.equals(command) || StompCommand.STOMP.equals(command)) {
                    autenticarConexion(accessor);
                } else if (StompCommand.SUBSCRIBE.equals(command)) {
                    asegurarSesionActiva(accessor);
                    validarSuscripcion(accessor);
                } else if (StompCommand.SEND.equals(command)) {
                    asegurarSesionActiva(accessor);
                    throw new TokenInvalidoException("Envío de mensajes STOMP desde cliente no permitido.");
                } else if (StompCommand.DISCONNECT.equals(command)) {
                    if (webSocketSessionRegistry != null) {
                        webSocketSessionRegistry.removerSesion(accessor.getSessionId());
                    }
                }

                return message;
            }

            private void autenticarConexion(StompHeaderAccessor accessor) {
                String authHeader = accessor.getFirstNativeHeader("Authorization");
                if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                    throw new TokenInvalidoException("Encabezado de autorización ausente o inválido para conexión WebSocket.");
                }
                UsernamePasswordAuthenticationToken authToken = autenticarToken(authHeader, accessor);
                accessor.setUser(authToken);
                if (webSocketSessionRegistry != null && authToken.getName() != null) {
                    webSocketSessionRegistry.asociarUsuario(accessor.getSessionId(), authToken.getName());
                }
            }

            private void asegurarSesionActiva(StompHeaderAccessor accessor) {
                if (accessor.getUser() == null) {
                    String authHeader = accessor.getFirstNativeHeader("Authorization");
                    if (authHeader != null && authHeader.startsWith("Bearer ")) {
                        accessor.setUser(autenticarToken(authHeader, accessor));
                        return;
                    }
                    throw new TokenInvalidoException("Suscripción rechazada: Sesión WebSocket no autenticada.");
                }

                Map<String, Object> attrs = accessor.getSessionAttributes();
                if (attrs != null) {
                    Object expObj = attrs.get(ATTR_TOKEN_EXPIRES_AT);
                    if (expObj instanceof Instant expiresAt && Instant.now().isAfter(expiresAt)) {
                        throw new TokenInvalidoException("Sesión WebSocket expirada.");
                    }
                    Object hashObj = attrs.get(ATTR_TOKEN_HASH);
                    if (hashObj instanceof String tokenHash && tokenBlacklistService.estaRevocadoPorHash(tokenHash)) {
                        throw new TokenInvalidoException("Sesión WebSocket revocada.");
                    }
                    Date issuedAt = attrs.get(ATTR_TOKEN_ISSUED_AT) instanceof Date d ? d : null;
                    if (tokenBlacklistService.esSesionUsuarioRevocada(accessor.getUser().getName(), issuedAt)) {
                        throw new TokenInvalidoException("Sesión de usuario invalidada para WebSocket.");
                    }
                }
            }

            private void validarSuscripcion(StompHeaderAccessor accessor) {
                Principal user = accessor.getUser();
                String destination = accessor.getDestination();
                if (destination == null || destination.isBlank()
                        || destination.contains("*") || destination.contains("?") || destination.contains("..")) {
                    throw new TokenInvalidoException("Destino WebSocket inválido.");
                }

                if ("/topic/admin/dashboard".equals(destination)) {
                    boolean autorizado = tieneRol(user, "ROLE_ADMINISTRADOR")
                            || tieneRol(user, "ROLE_TAQUILLERO")
                            || tieneRol(user, "ROLE_OPERARIO")
                            || tieneRol(user, "ROLE_COORDINADOR");
                    if (!autorizado) {
                        throw new TokenInvalidoException("Acceso denegado: suscripción a telemetría de ocupación requiere rol autorizado.");
                    }
                    return;
                }

                if ("/topic/admin/alertas".equals(destination)) {
                    if (!tieneRol(user, "ROLE_ADMINISTRADOR")) {
                        throw new TokenInvalidoException("Acceso denegado: suscripción a canal administrativo requiere rol ADMINISTRADOR.");
                    }
                    return;
                }

                Matcher atraccionMatcher = TOPIC_ATRACCION_PATTERN.matcher(destination);
                if (atraccionMatcher.matches()) {
                    if (tieneRol(user, "ROLE_ADMINISTRADOR") || tieneRol(user, "ROLE_COORDINADOR")) {
                        return;
                    }
                    if (tieneRol(user, "ROLE_OPERARIO")) {
                        Long atraccionId = Long.valueOf(atraccionMatcher.group(1));
                        if (asignacionOperarioRepository != null && (user.getName() == null
                                || !asignacionOperarioRepository.existsActivaByOperarioCorreoAndAtraccionId(user.getName(), atraccionId))) {
                            throw new TokenInvalidoException("Acceso denegado: el operario no tiene asignación activa en la atracción.");
                        }
                        return;
                    }
                    throw new TokenInvalidoException("Acceso denegado: suscripción a canal de atracción requiere rol OPERARIO, COORDINADOR o ADMINISTRADOR.");
                }

                throw new TokenInvalidoException("Acceso denegado: destino WebSocket no autorizado.");
            }

            private UsernamePasswordAuthenticationToken autenticarToken(String authHeader, StompHeaderAccessor accessor) {
                String token = jwtUtil.extraerTokenDelHeader(authHeader);
                if (tokenBlacklistService.estaRevocado(token)) {
                    throw new TokenInvalidoException("Sesión WebSocket revocada.");
                }
                Claims claims = jwtUtil.extraerClaims(token);
                if (claims == null || (claims.getExpiration() != null && claims.getExpiration().before(new Date()))) {
                    throw new TokenInvalidoException("Token JWT expirado o inválido.");
                }
                String correo = claims.getSubject();
                if (tokenBlacklistService.esSesionUsuarioRevocada(correo, claims.getIssuedAt())) {
                    throw new TokenInvalidoException("Sesión de usuario invalidada para WebSocket.");
                }

                Map<String, Object> attrs = accessor.getSessionAttributes();
                if (attrs != null) {
                    attrs.put(ATTR_TOKEN_HASH, HashUtil.sha256Hex(token));
                    attrs.put(ATTR_TOKEN_ISSUED_AT, claims.getIssuedAt());
                    if (claims.getExpiration() != null) {
                        attrs.put(ATTR_TOKEN_EXPIRES_AT, claims.getExpiration().toInstant());
                    }
                }

                String rol = (String) claims.get("rol");
                List<SimpleGrantedAuthority> authorities = (rol != null && !rol.isBlank())
                        ? List.of(new SimpleGrantedAuthority("ROLE_" + rol))
                        : List.of();
                return new UsernamePasswordAuthenticationToken(correo, null, authorities);
            }

            private boolean tieneRol(Principal principal, String roleName) {
                if (principal instanceof Authentication auth) {
                    return auth.getAuthorities().stream()
                            .anyMatch(a -> roleName.equals(a.getAuthority()));
                }
                return false;
            }
        });
    }
}
