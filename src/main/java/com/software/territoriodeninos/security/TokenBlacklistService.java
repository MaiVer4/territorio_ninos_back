package com.software.territoriodeninos.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.software.territoriodeninos.util.HashUtil;
import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Servicio de gestión de lista negra de tokens revocados (logout) e invalidación de sesiones de usuario.
 * Usa cachés Caffeine acotadas con expiración automática para evitar crecimiento sin límite en memoria.
 */
@Slf4j
@Service
public class TokenBlacklistService {

    private static final int MAX_REVOCADOS = 50_000;
    private static final int MAX_USUARIOS = 10_000;

    private final JwtUtil jwtUtil;
    private volatile long expirationHours = 24L;

    private volatile Cache<String, Instant> revocadosCache;
    private volatile Map<String, Instant> revocados;

    private volatile Cache<String, Boolean> usuariosBloqueadosCache;

    private volatile Cache<String, Instant> revocadoAntesDeCache;
    private volatile Map<String, Instant> revocadoAntesDePorUsuario;

    @Autowired
    public TokenBlacklistService(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
        inicializarCaches(24L);
    }

    @Value("${jwt.expiration.hours:24}")
    public void setExpirationHours(long expirationHours) {
        long horas = Math.max(1L, expirationHours);
        if (horas != this.expirationHours) {
            this.expirationHours = horas;
            inicializarCaches(horas);
        }
    }

    private void inicializarCaches(long horas) {
        long ttlHoras = Math.max(horas + 1L, 25L);
        this.revocadosCache = Caffeine.newBuilder()
                .maximumSize(MAX_REVOCADOS)
                .expireAfterWrite(ttlHoras, TimeUnit.HOURS)
                .build();
        this.revocados = this.revocadosCache.asMap();
        this.usuariosBloqueadosCache = Caffeine.newBuilder()
                .maximumSize(MAX_USUARIOS)
                .expireAfterWrite(ttlHoras, TimeUnit.HOURS)
                .build();
        this.revocadoAntesDeCache = Caffeine.newBuilder()
                .maximumSize(MAX_USUARIOS)
                .expireAfterWrite(ttlHoras, TimeUnit.HOURS)
                .build();
        this.revocadoAntesDePorUsuario = this.revocadoAntesDeCache.asMap();
    }

    public void revocar(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            Claims claims = jwtUtil.extraerClaims(token);
            Instant expira = claims.getExpiration() != null
                    ? claims.getExpiration().toInstant()
                    : Instant.now().plus(expirationHours, ChronoUnit.HOURS);
            revocados.put(HashUtil.sha256Hex(token), expira);
        } catch (Exception e) {
            log.debug("No se pudo extraer claims del token al revocar (token posiblemente expirado o malformado): {}", e.getMessage());
        }
    }

    public boolean estaRevocado(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        return estaRevocadoPorHash(HashUtil.sha256Hex(token));
    }

    public boolean estaRevocadoPorHash(String tokenHash) {
        if (tokenHash == null || tokenHash.isBlank()) {
            return false;
        }
        Instant expira = revocados.get(tokenHash);
        if (expira == null) {
            return false;
        }
        if (Instant.now().isAfter(expira)) {
            revocados.remove(tokenHash, expira);
            return false;
        }
        return true;
    }

    public void bloquearUsuario(String correo) {
        if (correo != null && !correo.isBlank()) {
            usuariosBloqueadosCache.put(correo.trim().toLowerCase(), Boolean.TRUE);
        }
    }

    public void desbloquearUsuario(String correo) {
        if (correo != null && !correo.isBlank()) {
            usuariosBloqueadosCache.invalidate(correo.trim().toLowerCase());
        }
    }

    public void revocarTokensEmitidosAntesDeAhora(String correo) {
        if (correo != null && !correo.isBlank()) {
            // +1s para cerrar la ventana dentro del mismo segundo dado que JWT NumericDate tiene resolución de 1s
            revocadoAntesDePorUsuario.put(
                    correo.trim().toLowerCase(),
                    Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(1)
            );
        }
    }

    public boolean esSesionUsuarioRevocada(String correo, Date issuedAt) {
        if (correo == null || correo.isBlank()) {
            return false;
        }
        String key = correo.trim().toLowerCase();
        if (Boolean.TRUE.equals(usuariosBloqueadosCache.getIfPresent(key))) {
            return true;
        }
        Instant corte = revocadoAntesDePorUsuario.get(key);
        if (corte != null) {
            if (issuedAt == null) {
                return true;
            }
            return issuedAt.toInstant().isBefore(corte);
        }
        return false;
    }

    @Scheduled(fixedRate = 900_000)
    public void purgarExpirados() {
        Instant ahora = Instant.now();
        revocados.entrySet().removeIf(e -> ahora.isAfter(e.getValue()));
        Instant limiteHistorico = ahora.minus(expirationHours + 1L, ChronoUnit.HOURS);
        revocadoAntesDePorUsuario.entrySet().removeIf(e -> e.getValue().isBefore(limiteHistorico));
        revocadosCache.cleanUp();
        revocadoAntesDeCache.cleanUp();
        usuariosBloqueadosCache.cleanUp();
    }
}
