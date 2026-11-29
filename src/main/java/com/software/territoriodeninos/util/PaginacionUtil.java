package com.software.territoriodeninos.util;

import com.software.territoriodeninos.exception.ReglaNegocioException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;

import java.util.List;

/**
 * Utilidad centralizada para aplicar paginación compatible hacia atrás en endpoints de listado.
 * Cuando {@code page} y {@code size} son nulos, retorna la colección completa preservando la
 * compatibilidad con clientes y pruebas existentes y adjunta la cabecera {@code X-Total-Count}.
 */
public final class PaginacionUtil {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 200;

    private PaginacionUtil() {
    }

    public static <T> ResponseEntity<List<T>> responderPaginado(List<T> items, Integer page, Integer size) {
        List<T> listaSegura = items != null ? items : List.of();
        int total = listaSegura.size();

        if (page == null && size == null) {
            return ResponseEntity.ok()
                    .header("X-Total-Count", String.valueOf(total))
                    .body(listaSegura);
        }

        int pagina = validarPagina(page);
        int tamano = validarTamano(size, DEFAULT_SIZE);

        int fromIndex = (int) Math.min((long) pagina * tamano, total);
        int toIndex = (int) Math.min((long) fromIndex + tamano, total);
        List<T> slice = listaSegura.subList(fromIndex, toIndex);

        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(total))
                .header("X-Page-Number", String.valueOf(pagina))
                .header("X-Page-Size", String.valueOf(tamano))
                .body(slice);
    }

    public static Pageable crearPageable(Integer page, Integer size, int defaultSize, Sort sort) {
        int pagina = validarPagina(page);
        int tamano = validarTamano(size, defaultSize > 0 ? Math.min(defaultSize, MAX_SIZE) : DEFAULT_SIZE);
        return sort != null ? PageRequest.of(pagina, tamano, sort) : PageRequest.of(pagina, tamano);
    }

    public static <T> ResponseEntity<List<T>> responderPage(Page<T> pagina) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(pagina.getTotalElements()))
                .header("X-Page-Number", String.valueOf(pagina.getNumber()))
                .header("X-Page-Size", String.valueOf(pagina.getSize()))
                .body(pagina.getContent());
    }

    private static int validarPagina(Integer page) {
        int pagina = page != null ? page : DEFAULT_PAGE;
        if (pagina < 0) {
            throw new ReglaNegocioException("El parámetro 'page' debe ser mayor o igual a 0.");
        }
        return pagina;
    }

    private static int validarTamano(Integer size, int fallback) {
        int tamano = size != null ? size : fallback;
        if (tamano < 1 || tamano > MAX_SIZE) {
            throw new ReglaNegocioException("El parámetro 'size' debe estar entre 1 y " + MAX_SIZE + ".");
        }
        return tamano;
    }
}
