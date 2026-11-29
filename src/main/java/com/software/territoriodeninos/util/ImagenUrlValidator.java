package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validador centralizado de URLs o rutas locales de imagen para atracciones y paquetes de alquiler.
 * Solo permite rutas locales bajo {@code /images/} o URLs HTTPS válidas sin path traversal ni esquemas inseguros.
 */
public final class ImagenUrlValidator {

    private static final int MAX_LENGTH = 500;
    private static final Pattern RUTA_LOCAL_PERMITIDA =
            Pattern.compile("^/images/[a-zA-Z0-9._/-]+\\.(webp|png|jpe?g)$", Pattern.CASE_INSENSITIVE);

    private ImagenUrlValidator() {
    }

    public static String normalizarYValidar(String imagenUrl) {
        if (imagenUrl == null || imagenUrl.isBlank()) {
            return null;
        }
        String limpia = imagenUrl.trim();
        if (limpia.length() > MAX_LENGTH
                || limpia.contains("..")
                || limpia.contains("\\")
                || limpia.indexOf('\r') >= 0
                || limpia.indexOf('\n') >= 0) {
            throw new ReglaNegocioException("La URL de la imagen no es válida.");
        }

        if (RUTA_LOCAL_PERMITIDA.matcher(limpia).matches()) {
            return limpia;
        }

        String lower = limpia.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://")) {
            throw new ReglaNegocioException(
                    "La URL de la imagen debe ser una ruta local /images/... (.webp, .png, .jpg, .jpeg) o comenzar con https://."
            );
        }

        try {
            URI uri = new URI(limpia);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getRawUserInfo() != null) {
                throw new ReglaNegocioException("La URL HTTPS de la imagen no es válida.");
            }
            return limpia;
        } catch (URISyntaxException ex) {
            throw new ReglaNegocioException("La URL de la imagen no tiene una sintaxis válida.");
        }
    }
}
