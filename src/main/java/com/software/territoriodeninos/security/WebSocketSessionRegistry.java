package com.software.territoriodeninos.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Registro de sesiones WebSocket activas por usuario para permitir
 * su revocación e invalidación inmediata tras logout, inactivación, cambio de rol o reasignación.
 */
@Slf4j
@Component
public class WebSocketSessionRegistry {

    private final ConcurrentHashMap<String, WebSocketSession> sessionsById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Set<String>> sessionIdsByCorreo = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> correoBySessionId = new ConcurrentHashMap<>();

    public void registrarTransporte(WebSocketSession session) {
        if (session == null || session.getId() == null) {
            return;
        }
        sessionsById.put(session.getId(), session);
    }

    public void asociarUsuario(String sessionId, String correo) {
        if (sessionId == null || sessionId.isBlank() || correo == null || correo.isBlank()) {
            return;
        }
        String correoNorm = correo.trim().toLowerCase(Locale.ROOT);
        correoBySessionId.put(sessionId, correoNorm);
        sessionIdsByCorreo.computeIfAbsent(correoNorm, k -> ConcurrentHashMap.newKeySet()).add(sessionId);
    }

    public void removerSesion(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        sessionsById.remove(sessionId);
        String correo = correoBySessionId.remove(sessionId);
        if (correo != null) {
            Set<String> ids = sessionIdsByCorreo.get(correo);
            if (ids != null) {
                ids.remove(sessionId);
                if (ids.isEmpty()) {
                    sessionIdsByCorreo.remove(correo, ids);
                }
            }
        }
    }

    public void desconectarUsuario(String correo) {
        if (correo == null || correo.isBlank()) {
            return;
        }
        String correoNorm = correo.trim().toLowerCase(Locale.ROOT);
        Set<String> ids = sessionIdsByCorreo.remove(correoNorm);
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (String sessionId : ids) {
            correoBySessionId.remove(sessionId);
            WebSocketSession session = sessionsById.remove(sessionId);
            if (session != null && session.isOpen()) {
                try {
                    session.close(CloseStatus.POLICY_VIOLATION);
                } catch (IOException ex) {
                    log.debug("No se pudo cerrar sesión WebSocket {} de {}: {}", sessionId, correoNorm, ex.getMessage());
                }
            }
        }
    }

    public int countSesionesActivas(String correo) {
        if (correo == null || correo.isBlank()) {
            return 0;
        }
        Set<String> ids = sessionIdsByCorreo.get(correo.trim().toLowerCase(Locale.ROOT));
        return ids != null ? ids.size() : 0;
    }
}
