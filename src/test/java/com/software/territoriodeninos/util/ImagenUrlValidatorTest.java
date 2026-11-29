package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImagenUrlValidatorTest {

    @Test
    void aceptaNulosBlanksYRutasSeguras() {
        assertNull(ImagenUrlValidator.normalizarYValidar(null));
        assertNull(ImagenUrlValidator.normalizarYValidar("   "));
        assertEquals("/images/inflables/toro.webp",
                ImagenUrlValidator.normalizarYValidar("  /images/inflables/toro.webp  "));
        assertEquals("/images/carrusel.JPG",
                ImagenUrlValidator.normalizarYValidar("/images/carrusel.JPG"));
        assertEquals("https://cdn.territoriodeninos.com/assets/foto.png?v=1",
                ImagenUrlValidator.normalizarYValidar("https://cdn.territoriodeninos.com/assets/foto.png?v=1"));
    }

    @Test
    void rechazaEsquemasInsegurosYPathTraversal() {
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("javascript:alert(1)"));
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("data:image/png;base64,iVBORw0KGgo="));
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("http://inseguro.com/imagen.jpg"));
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("/images/../../etc/passwd.png"));
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("//evil.example/img.png"));
        assertThrows(ReglaNegocioException.class,
                () -> ImagenUrlValidator.normalizarYValidar("https://user:pass@cdn.example.com/a.png"));
    }
}
