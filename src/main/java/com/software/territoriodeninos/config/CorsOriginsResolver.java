package com.software.territoriodeninos.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Resuelve los orígenes CORS y WebSocket de forma centralizada sin duplicar patrones entre filtros y STOMP.
 */
@Getter
@Setter
@Component
public class CorsOriginsResolver {

    private static final List<String> DEV_LOCAL_PATTERNS = List.of(
            "http://localhost:*",
            "https://localhost:*",
            "http://127.0.0.1:*",
            "https://127.0.0.1:*"
    );

    private static final List<String> DEV_PRIVATE_NETWORK_PATTERNS = List.of(
            "http://192.168.*:*",
            "http://10.*:*",
            "http://172.16.*:*",
            "http://172.17.*:*",
            "http://172.18.*:*",
            "http://172.19.*:*",
            "http://172.20.*:*",
            "http://172.21.*:*",
            "http://172.22.*:*",
            "http://172.23.*:*",
            "http://172.24.*:*",
            "http://172.25.*:*",
            "http://172.26.*:*",
            "http://172.27.*:*",
            "http://172.28.*:*",
            "http://172.29.*:*",
            "http://172.30.*:*",
            "http://172.31.*:*",
            "https://192.168.*:*",
            "https://10.*:*",
            "https://172.16.*:*",
            "https://172.17.*:*",
            "https://172.18.*:*",
            "https://172.19.*:*",
            "https://172.20.*:*",
            "https://172.21.*:*",
            "https://172.22.*:*",
            "https://172.23.*:*",
            "https://172.24.*:*",
            "https://172.25.*:*",
            "https://172.26.*:*",
            "https://172.27.*:*",
            "https://172.28.*:*",
            "https://172.29.*:*",
            "https://172.30.*:*",
            "https://172.31.*:*"
    );

    @Value("${app.cors.allowed-origins:${app.frontend.url:http://localhost:4200}}")
    private String allowedOrigins;

    @Value("${app.cors.allow-local-patterns:false}")
    private boolean allowLocalPatterns;

    @Value("${app.cors.allow-private-network-patterns:false}")
    private boolean allowPrivateNetworkPatterns;

    public List<String> resolveOriginPatterns() {
        List<String> origins = new ArrayList<>();
        if (allowLocalPatterns) {
            origins.addAll(DEV_LOCAL_PATTERNS);
        }
        if (allowPrivateNetworkPatterns) {
            origins.addAll(DEV_PRIVATE_NETWORK_PATTERNS);
        }
        if (allowedOrigins != null && !allowedOrigins.isBlank()) {
            for (String origin : allowedOrigins.split(",")) {
                String trimmed = origin.trim();
                if (!trimmed.isEmpty() && !origins.contains(trimmed)) {
                    origins.add(trimmed);
                }
            }
        }
        if (origins.isEmpty()) {
            origins.add("http://localhost:4200");
        }
        return origins;
    }
}
