package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Utilidad para validación de entropía/formato de Idempotency-Key y cálculo
 * en tiempo constante de fingerprints SHA-256 para prevenir IDOR entre clientes.
 */
public final class IdempotencyUtil {

    public static final int MIN_KEY_LENGTH = 16;
    public static final int MAX_KEY_LENGTH = 100;
    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{16,100}$");
    private static final String SEPARADOR = "\u001F";

    private IdempotencyUtil() {
    }

    public static String validarYNormalizarClave(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String limpia = rawKey.trim();
        if (limpia.length() < MIN_KEY_LENGTH || limpia.length() > MAX_KEY_LENGTH) {
            throw new ReglaNegocioException(
                    "La cabecera Idempotency-Key debe tener entre " + MIN_KEY_LENGTH + " y " + MAX_KEY_LENGTH + " caracteres."
            );
        }
        if (!SAFE_KEY_PATTERN.matcher(limpia).matches()) {
            throw new ReglaNegocioException(
                    "La cabecera Idempotency-Key contiene caracteres no permitidos."
            );
        }
        return limpia;
    }

    public static String calcularFingerprint(String... partes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            if (partes != null) {
                for (int i = 0; i < partes.length; i++) {
                    if (i > 0) {
                        digest.update(SEPARADOR.getBytes(StandardCharsets.UTF_8));
                    }
                    String valor = partes[i] != null ? partes[i].trim() : "";
                    digest.update(valor.getBytes(StandardCharsets.UTF_8));
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible en la JVM", ex);
        }
    }

    public static boolean coincideFingerprint(String esperado, String actual) {
        if (esperado == null || esperado.isBlank() || actual == null || actual.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                esperado.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}
