package com.software.territoriodeninos.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.software.territoriodeninos.exception.RateLimitExceededException;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class TiendaRateLimitService {

    public static final int MAX_COMPRAS_POR_MINUTO = 10;
    public static final int MAX_CONSULTAS_POR_MINUTO = 20;

    private final Cache<String, AtomicInteger> purchaseIpCounter = Caffeine.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .maximumSize(10_000)
            .build();

    private final Cache<String, AtomicInteger> purchaseDocCounter = Caffeine.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .maximumSize(10_000)
            .build();

    private final Cache<String, AtomicInteger> lookupIpCounter = Caffeine.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .maximumSize(10_000)
            .build();

    public void verificarLimiteCompra(String clientIp, String documento) {
        String ipKey = normalizarClave(clientIp);
        if (incrementarYValidar(purchaseIpCounter, ipKey, MAX_COMPRAS_POR_MINUTO)) {
            throw new RateLimitExceededException(
                    "Demasiadas solicitudes de compra desde esta dirección IP. Intente nuevamente en 1 minuto."
            );
        }
        String docKey = normalizarClave(documento);
        if (!"unknown".equals(docKey) && incrementarYValidar(purchaseDocCounter, docKey, MAX_COMPRAS_POR_MINUTO)) {
            throw new RateLimitExceededException(
                    "Demasiadas solicitudes de compra para este documento. Intente nuevamente en 1 minuto."
            );
        }
    }

    public void verificarLimiteConsultaBoletos(String clientIp) {
        String ipKey = normalizarClave(clientIp);
        if (incrementarYValidar(lookupIpCounter, ipKey, MAX_CONSULTAS_POR_MINUTO)) {
            throw new RateLimitExceededException(
                    "Demasiadas consultas de boletos desde esta dirección IP. Intente nuevamente en 1 minuto."
            );
        }
    }

    private boolean incrementarYValidar(Cache<String, AtomicInteger> cache, String key, int maxRequests) {
        AtomicInteger counter = cache.get(key, k -> new AtomicInteger(0));
        return counter != null && counter.incrementAndGet() > maxRequests;
    }

    private String normalizarClave(String value) {
        return (value != null && !value.isBlank()) ? value.trim().toLowerCase() : "unknown";
    }
}
