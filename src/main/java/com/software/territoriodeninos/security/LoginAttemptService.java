package com.software.territoriodeninos.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.software.territoriodeninos.exception.RateLimitExceededException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Servicio para protección contra ataques de fuerza bruta (RNF7).
 * Bloquea temporalmente el inicio de sesión por 15 minutos tras 5 intentos fallidos consecutivos.
 * Usa caché Caffeine acotada con evicción O(1) para evitar agotamiento de memoria o CPU O(N²).
 */
@Service
public class LoginAttemptService {

    public static final int MAX_ATTEMPTS = 5;
    public static final int LOCKOUT_MINUTES = 15;
    public static final int MAX_CACHE_ENTRIES = 10_000;

    private static class AttemptRecord {
        volatile int attempts;
        volatile Instant lockedUntil;
        volatile Instant lastAttempt;

        AttemptRecord(int attempts) {
            this.attempts = attempts;
            this.lastAttempt = Instant.now();
        }
    }

    private final Cache<String, AttemptRecord> caffeineCache = Caffeine.newBuilder()
            .maximumSize(MAX_CACHE_ENTRIES)
            .expireAfterAccess(LOCKOUT_MINUTES + 1L, TimeUnit.MINUTES)
            .build();

    private final Map<String, AttemptRecord> attemptsCache = caffeineCache.asMap();

    private final Cache<String, AtomicInteger> ipRateCache = Caffeine.newBuilder()
            .maximumSize(MAX_CACHE_ENTRIES)
            .expireAfterWrite(LOCKOUT_MINUTES, TimeUnit.MINUTES)
            .build();

    public void verificarLimiteIp(String clientIp, String scope, int maxSolicitudes) {
        if (clientIp == null || clientIp.isBlank()) {
            return;
        }
        String cacheKey = (scope != null ? scope : "auth") + ":" + clientIp.trim().toLowerCase();
        AtomicInteger counter = ipRateCache.get(cacheKey, k -> new AtomicInteger(0));
        if (counter != null && counter.incrementAndGet() > maxSolicitudes) {
            throw new RateLimitExceededException(
                    "Demasiadas solicitudes de autenticación desde esta dirección IP. Intente nuevamente en " + LOCKOUT_MINUTES + " minutos."
            );
        }
    }

    public void loginSucceeded(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        attemptsCache.remove(key.toLowerCase().trim());
    }

    public void loginFailed(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        String normalized = key.toLowerCase().trim();
        attemptsCache.compute(normalized, (k, record) -> {
            Instant now = Instant.now();
            if (record == null) {
                return new AttemptRecord(1);
            }
            record.lastAttempt = now;
            if (record.lockedUntil != null && now.isAfter(record.lockedUntil)) {
                record.attempts = 1;
                record.lockedUntil = null;
                return record;
            }
            record.attempts++;
            if (record.attempts >= MAX_ATTEMPTS) {
                record.lockedUntil = now.plus(LOCKOUT_MINUTES, ChronoUnit.MINUTES);
            }
            return record;
        });
    }

    public boolean isBlocked(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String normalized = key.toLowerCase().trim();
        AttemptRecord record = attemptsCache.get(normalized);
        if (record == null) {
            return false;
        }
        if (record.lockedUntil != null) {
            if (Instant.now().isBefore(record.lockedUntil)) {
                return true;
            } else {
                attemptsCache.remove(normalized, record);
                return false;
            }
        }
        return false;
    }

    public long getRemainingLockoutMinutes(String key) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        String normalized = key.toLowerCase().trim();
        AttemptRecord record = attemptsCache.get(normalized);
        if (record != null && record.lockedUntil != null) {
            long seconds = ChronoUnit.SECONDS.between(Instant.now(), record.lockedUntil);
            if (seconds <= 0) {
                return 0;
            }
            return Math.max(1, (seconds + 59) / 60);
        }
        return 0;
    }

    public void reset(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        attemptsCache.remove(key.toLowerCase().trim());
    }

    /**
     * Purga periódica de registros inactivos o con bloqueo vencido y mantenimiento de Caffeine.
     */
    @Scheduled(fixedRate = 900_000)
    public void limpiarRegistrosExpirados() {
        Instant limiteInactividad = Instant.now().minus(LOCKOUT_MINUTES, ChronoUnit.MINUTES);
        Instant ahora = Instant.now();
        attemptsCache.entrySet().removeIf(entry -> {
            AttemptRecord record = entry.getValue();
            if (record.lockedUntil != null) {
                return ahora.isAfter(record.lockedUntil);
            }
            return record.lastAttempt != null && record.lastAttempt.isBefore(limiteInactividad);
        });
        caffeineCache.cleanUp();
    }
}
