package com.software.territoriodeninos.service;

import com.software.territoriodeninos.exception.ReglaNegocioException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TiendaWebhookHelperTest {

    private final TiendaWebhookHelper helper = new TiendaWebhookHelper();

    @Test
    void validarFirmaWebhook_firmaValidaConYSinPrefijo_autoriza() throws Exception {
        String secret = "secret-webhook-key";
        String payload = "{\"codigoOrden\":\"ORD-123\",\"estado\":\"APROBADO\"}";
        String hex = firmarHex(payload, secret);

        assertDoesNotThrow(() -> helper.validarFirmaWebhook(payload, hex, secret));
        assertDoesNotThrow(() -> helper.validarFirmaWebhook(payload, "sha256=" + hex, secret));
    }

    @Test
    void validarFirmaWebhook_firmaInvalidaOSecretoVacio_deniega() {
        assertThrows(AccessDeniedException.class,
                () -> helper.validarFirmaWebhook("{}", "abc", ""));
        assertThrows(AccessDeniedException.class,
                () -> helper.validarFirmaWebhook("{}", "firma-incorrecta", "secret-webhook-key"));
    }

    @Test
    void generarCodigoOrdenUnico_retornaCodigoYFallTrasCincoColisiones() {
        String codigo = helper.generarCodigoOrdenUnico(c -> false);
        assertTrue(codigo.startsWith("ORD-"));
        assertEquals(16, codigo.length());

        AtomicInteger intentos = new AtomicInteger(0);
        assertThrows(ReglaNegocioException.class, () -> helper.generarCodigoOrdenUnico(c -> {
            intentos.incrementAndGet();
            return true;
        }));
        assertEquals(5, intentos.get());
    }

    private String firmarHex(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
