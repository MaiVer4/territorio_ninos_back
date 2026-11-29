package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PaginacionUtilTest {

    @Test
    void responderPaginado_sinParametros_retornaListaCompletaConHeaderTotal() {
        List<String> datos = List.of("a", "b", "c");

        ResponseEntity<List<String>> respuesta = PaginacionUtil.responderPaginado(datos, null, null);

        assertEquals(datos, respuesta.getBody());
        assertEquals("3", respuesta.getHeaders().getFirst("X-Total-Count"));
        assertNull(respuesta.getHeaders().getFirst("X-Page-Number"));
    }

    @Test
    void responderPaginado_conPaginaYTamano_retornaSublistaYHeaders() {
        List<String> datos = List.of("a", "b", "c", "d", "e");

        ResponseEntity<List<String>> respuesta = PaginacionUtil.responderPaginado(datos, 1, 2);

        assertEquals(List.of("c", "d"), respuesta.getBody());
        assertEquals("5", respuesta.getHeaders().getFirst("X-Total-Count"));
        assertEquals("1", respuesta.getHeaders().getFirst("X-Page-Number"));
        assertEquals("2", respuesta.getHeaders().getFirst("X-Page-Size"));
    }

    @Test
    void responderPaginado_parametrosInvalidos_lanzaReglaNegocio() {
        List<String> datos = List.of("a");
        assertThrows(ReglaNegocioException.class, () -> PaginacionUtil.responderPaginado(datos, -1, 10));
        assertThrows(ReglaNegocioException.class, () -> PaginacionUtil.responderPaginado(datos, 0, 0));
        assertThrows(ReglaNegocioException.class, () -> PaginacionUtil.responderPaginado(datos, 0, 201));
    }

    @Test
    void crearPageable_aplicaTopeMaximoYOrden() {
        Pageable pageable = PaginacionUtil.crearPageable(2, 50, 20, Sort.by("nombre").ascending());
        assertEquals(2, pageable.getPageNumber());
        assertEquals(50, pageable.getPageSize());
        assertEquals(Sort.Direction.ASC, pageable.getSort().getOrderFor("nombre").getDirection());
    }
}
