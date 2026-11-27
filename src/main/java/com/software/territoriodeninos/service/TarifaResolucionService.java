package com.software.territoriodeninos.service;

import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.DetalleVenta;
import com.software.territoriodeninos.exception.ReglaNegocioException;
import com.software.territoriodeninos.util.TipoAtraccion;
import com.software.territoriodeninos.util.TipoTarifa;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

@Service
public class TarifaResolucionService {

    public int resolverDuracionBase(Atraccion atraccion) {
        return (atraccion != null && atraccion.getDuracionMinutosBase() != null && atraccion.getDuracionMinutosBase() > 0)
                ? atraccion.getDuracionMinutosBase()
                : 15;
    }

    public BigDecimal calcularPrecioMinutoBase(Atraccion atraccion) {
        if (atraccion == null) {
            throw new ReglaNegocioException("La atracción es obligatoria para calcular la tarifa base.");
        }
        if (TipoAtraccion.EVENTOS_CAIDAS.equals(atraccion.getTipo())) {
            throw new ReglaNegocioException(
                    "La modalidad MINUTO_BASE no aplica para atracciones de tipo EVENTOS_CAIDAS ('" + atraccion.getNombre() + "')."
            );
        }
        if (atraccion.getTarifaMinuto() == null || atraccion.getTarifaMinuto().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ReglaNegocioException(
                    "La atracción '" + atraccion.getNombre() + "' no tiene una tarifa por minuto válida configurada."
            );
        }
        int duracionBase = resolverDuracionBase(atraccion);
        return atraccion.getTarifaMinuto()
                .multiply(BigDecimal.valueOf(duracionBase))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public void validarCombinacionTarifa(
            TipoTarifa tipoTarifa,
            Long tarifaTiempoId,
            Long tarifaEventoId,
            Atraccion atraccion
    ) {
        if (tipoTarifa == null) {
            throw new ReglaNegocioException("El tipo de tarifa es obligatorio.");
        }
        switch (tipoTarifa) {
            case TIEMPO -> {
                if (tarifaEventoId != null) {
                    throw new ReglaNegocioException("Una tarifa de tipo TIEMPO no puede especificar tarifaEventoId.");
                }
            }
            case EVENTO -> {
                if (tarifaTiempoId != null) {
                    throw new ReglaNegocioException("Una tarifa de tipo EVENTO no puede especificar tarifaTiempoId.");
                }
            }
            case MINUTO_BASE -> {
                if (tarifaTiempoId != null || tarifaEventoId != null) {
                    throw new ReglaNegocioException("La modalidad MINUTO_BASE no debe especificar tarifaTiempoId ni tarifaEventoId.");
                }
                if (atraccion != null && TipoAtraccion.EVENTOS_CAIDAS.equals(atraccion.getTipo())) {
                    throw new ReglaNegocioException("La modalidad MINUTO_BASE no aplica para atracciones de tipo EVENTOS_CAIDAS.");
                }
            }
        }
    }

    public int resolverDuracionMinutosDetalle(DetalleVenta detalle, Map<Long, Integer> duracionesPorTarifa) {
        if (detalle == null) {
            return 15;
        }
        Atraccion atraccion = detalle.getAtraccion();
        if (TipoTarifa.TIEMPO.equals(detalle.getTipoTarifa()) && detalle.getTarifaTiempoId() != null && duracionesPorTarifa != null) {
            Integer duracion = duracionesPorTarifa.get(detalle.getTarifaTiempoId());
            if (duracion != null && duracion > 0) {
                return duracion;
            }
        }
        return resolverDuracionBase(atraccion);
    }

    public String resolverModalidadTexto(
            DetalleVenta dv,
            Atraccion atr,
            Map<Long, Integer> duracionesPorTarifa,
            Map<Long, Integer> intentosPorTarifa
    ) {
        if (dv == null || dv.getTipoTarifa() == null) {
            return "TICKET";
        }
        if (dv.getTarifaTiempoId() != null && duracionesPorTarifa != null && duracionesPorTarifa.containsKey(dv.getTarifaTiempoId())) {
            return duracionesPorTarifa.get(dv.getTarifaTiempoId()) + " min";
        }
        if (dv.getTarifaEventoId() != null && intentosPorTarifa != null && intentosPorTarifa.containsKey(dv.getTarifaEventoId())) {
            return intentosPorTarifa.get(dv.getTarifaEventoId()) + " caídas";
        }
        return switch (dv.getTipoTarifa()) {
            case MINUTO_BASE -> resolverDuracionBase(atr) + " min (Base)";
            case TIEMPO -> resolverDuracionBase(atr) + " min";
            case EVENTO -> {
                int caidas = (atr != null && atr.getCaidasLimite() != null && atr.getCaidasLimite() > 0)
                        ? atr.getCaidasLimite() : 3;
                yield caidas + " caídas";
            }
        };
    }
}
