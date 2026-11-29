package com.software.territoriodeninos.service;

import com.software.territoriodeninos.exception.ReglaNegocioException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.function.Predicate;

/**
 * Helper cohesivo para verificación HMAC-SHA256 de webhooks de pago
 * y generación criptográficamente segura de códigos de orden de tienda online.
 */
@Component
public class TiendaWebhookHelper {

    private static final String ORDEN_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String ALFABETO_NO_AMBIGUO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String generarCodigoOrdenUnico(Predicate<String> existeCodigoOrden) {
        return generarCodigoConPrefijoUnico("ORD-", 12, ORDEN_ALPHABET, 5, existeCodigoOrden);
    }

    public String generarCodigoConPrefijoUnico(
            String prefijo,
            int longitudAleatoria,
            Predicate<String> existeCodigo
    ) {
        return generarCodigoConPrefijoUnico(prefijo, longitudAleatoria, ALFABETO_NO_AMBIGUO, 10, existeCodigo);
    }

    private String generarCodigoConPrefijoUnico(
            String prefijo,
            int longitudAleatoria,
            String alfabeto,
            int maxIntentos,
            Predicate<String> existeCodigo
    ) {
        for (int intento = 0; intento < maxIntentos; intento++) {
            StringBuilder sb = new StringBuilder(prefijo);
            for (int i = 0; i < longitudAleatoria; i++) {
                sb.append(alfabeto.charAt(SECURE_RANDOM.nextInt(alfabeto.length())));
            }
            String codigo = sb.toString();
            if (existeCodigo == null || !existeCodigo.test(codigo)) {
                return codigo;
            }
        }
        throw new ReglaNegocioException("No fue posible generar un código único con prefijo " + prefijo);
    }

    public void validarFirmaWebhook(String rawPayload, String signatureHeader, String webhookSecret) {
        if (webhookSecret == null || webhookSecret.isBlank()
                || rawPayload == null
                || signatureHeader == null || signatureHeader.isBlank()) {
            throw new AccessDeniedException("Firma de webhook inválida");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(rawPayload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            String recibida = signatureHeader.trim().toLowerCase();
            if (recibida.startsWith("sha256=")) {
                recibida = recibida.substring(7);
            }
            if (!MessageDigest.isEqual(
                    hex.toString().getBytes(StandardCharsets.UTF_8),
                    recibida.getBytes(StandardCharsets.UTF_8)
            )) {
                throw new AccessDeniedException("Firma de webhook inválida");
            }
        } catch (AccessDeniedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AccessDeniedException("Firma de webhook inválida");
        }
    }
}
