package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ReporteGraficosDTO;
import com.software.territoriodeninos.dto.DatasetGraficoDTO;
import com.software.territoriodeninos.dto.GraficoTendenciaDTO;
import com.software.territoriodeninos.entity.Venta;
import com.software.territoriodeninos.repository.SesionJuegoRepository;
import com.software.territoriodeninos.repository.VentaRepository;
import com.software.territoriodeninos.util.EstadoVenta;
import com.software.territoriodeninos.util.FechaParametroUtil;
import com.software.territoriodeninos.util.MetodoPago;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
public class EstadisticasReporteServiceImpl implements EstadisticasReporteService {

    private final SesionJuegoRepository sesionJuegoRepository;
    private final VentaRepository ventaRepository;

    @Override
    @Transactional(readOnly = true)
    public GraficoTendenciaDTO obtenerHorasPico(LocalDateTime inicio, LocalDateTime fin) {
        LocalDateTime fechaFin = fin != null ? fin : LocalDateTime.now();
        LocalDateTime fechaInicio = inicio != null ? inicio : fechaFin.minusDays(7);

        List<Object[]> rawHoras = sesionJuegoRepository.countSesionesPorHoraEnPeriodo(fechaInicio, fechaFin);

        // Agrupación en intervalos de 1 hora entre las 08:00 y las 20:00 (HU-40.02)
        Map<Integer, Long> conteoPorHora = new HashMap<>();
        for (int h = 8; h < 20; h++) {
            conteoPorHora.put(h, 0L);
        }

        long totalEnRango = 0;
        if (rawHoras != null) {
            for (Object[] row : rawHoras) {
                if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                    continue;
                }
                int hour = ((Number) row[0]).intValue();
                long cantidad = ((Number) row[1]).longValue();
                if (hour >= 8 && hour < 20) {
                    conteoPorHora.put(hour, conteoPorHora.get(hour) + cantidad);
                    totalEnRango += cantidad;
                }
            }
        }

        List<DatasetGraficoDTO.PuntoGraficoDTO> puntos = new ArrayList<>();
        for (int h = 8; h < 20; h++) {
            long conteo = conteoPorHora.get(h);
            double pct = totalEnRango > 0
                    ? BigDecimal.valueOf((conteo * 100.0) / totalEnRango).setScale(2, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;

            String etiqueta = String.format("%02d:00 - %02d:00", h, h + 1);
            puntos.add(DatasetGraficoDTO.PuntoGraficoDTO.builder()
                    .etiqueta(etiqueta)
                    .valor((double) conteo)
                    .porcentajeRelativo(pct)
                    .build());
        }

        DatasetGraficoDTO dataset = DatasetGraficoDTO.builder()
                .nombreSerie("Afluencia de Menores por Franja Horaria (08:00 - 20:00)")
                .puntos(puntos)
                .build();

        return GraficoTendenciaDTO.builder()
                .titulo("Horas Pico de Afluencia")
                .periodo(fechaInicio.format(DateTimeFormatter.ISO_LOCAL_DATE) + " al " + fechaFin.format(DateTimeFormatter.ISO_LOCAL_DATE))
                .totalAcumulado((double) totalEnRango)
                .dataset(dataset)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public GraficoTendenciaDTO obtenerDistribucionMetodosPago(LocalDateTime inicio, LocalDateTime fin) {
        LocalDateTime fechaFin = fin != null ? fin : LocalDateTime.now();
        LocalDateTime fechaInicio = inicio != null ? inicio : fechaFin.minusDays(30);

        List<Object[]> rawMetodos = ventaRepository.sumVentasPorMetodoPago(fechaInicio, fechaFin);

        BigDecimal totalRecaudado = BigDecimal.ZERO;
        Map<String, BigDecimal> montosPorMetodo = new LinkedHashMap<>();

        for (Object[] row : rawMetodos) {
            MetodoPago metodo = (MetodoPago) row[0];
            BigDecimal monto = (BigDecimal) row[1];
            if (metodo != null && monto != null) {
                montosPorMetodo.put(metodo.name(), monto);
                totalRecaudado = totalRecaudado.add(monto);
            }
        }

        List<DatasetGraficoDTO.PuntoGraficoDTO> puntos = new ArrayList<>();
        double totalDouble = totalRecaudado.doubleValue();

        for (Map.Entry<String, BigDecimal> entry : montosPorMetodo.entrySet()) {
            double monto = entry.getValue().doubleValue();
            double pct = totalDouble > 0
                    ? BigDecimal.valueOf((monto * 100.0) / totalDouble).setScale(2, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;

            puntos.add(DatasetGraficoDTO.PuntoGraficoDTO.builder()
                    .etiqueta(entry.getKey())
                    .valor(monto)
                    .porcentajeRelativo(pct)
                    .build());
        }

        DatasetGraficoDTO dataset = DatasetGraficoDTO.builder()
                .nombreSerie("Distribución de Ingresos por Método de Pago")
                .puntos(puntos)
                .build();

        return GraficoTendenciaDTO.builder()
                .titulo("Distribución por Métodos de Pago")
                .periodo(fechaInicio.format(DateTimeFormatter.ISO_LOCAL_DATE) + " al " + fechaFin.format(DateTimeFormatter.ISO_LOCAL_DATE))
                .totalAcumulado(totalDouble)
                .dataset(dataset)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public GraficoTendenciaDTO obtenerEvolucionIngresosUltimos7Dias() {
        LocalDate hoy = LocalDate.now();
        LocalDate hace7Dias = hoy.minusDays(6);
        LocalDateTime inicio = hace7Dias.atStartOfDay();
        LocalDateTime fin = hoy.atTime(java.time.LocalTime.MAX);

        List<Object[]> rawDiario = ventaRepository.sumVentasDiariasPorRango(inicio, fin);

        Map<LocalDate, BigDecimal> ingresosPorDia = new HashMap<>();
        for (int i = 0; i < 7; i++) {
            ingresosPorDia.put(hace7Dias.plusDays(i), BigDecimal.ZERO);
        }

        BigDecimal total7Dias = BigDecimal.ZERO;
        if (rawDiario != null) {
            for (Object[] row : rawDiario) {
                if (row == null || row.length < 4 || row[0] == null || row[1] == null || row[2] == null) {
                    continue;
                }
                LocalDate dia = LocalDate.of(
                        ((Number) row[0]).intValue(),
                        ((Number) row[1]).intValue(),
                        ((Number) row[2]).intValue()
                );
                BigDecimal monto = row[3] instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
                ingresosPorDia.merge(dia, monto, BigDecimal::add);
                total7Dias = total7Dias.add(monto);
            }
        }

        List<DatasetGraficoDTO.PuntoGraficoDTO> puntos = new ArrayList<>();
        double totalDouble = total7Dias.doubleValue();

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        for (int i = 0; i < 7; i++) {
            LocalDate dia = hace7Dias.plusDays(i);
            BigDecimal montoDia = ingresosPorDia.getOrDefault(dia, BigDecimal.ZERO);
            double val = montoDia.doubleValue();
            double pct = totalDouble > 0
                    ? BigDecimal.valueOf((val * 100.0) / totalDouble).setScale(2, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;

            puntos.add(DatasetGraficoDTO.PuntoGraficoDTO.builder()
                    .etiqueta(dia.format(dtf))
                    .valor(val)
                    .porcentajeRelativo(pct)
                    .build());
        }

        DatasetGraficoDTO dataset = DatasetGraficoDTO.builder()
                .nombreSerie("Evolución Diaria de Ventas")
                .puntos(puntos)
                .build();

        return GraficoTendenciaDTO.builder()
                .titulo("Evolución de Ingresos - Últimos 7 Días")
                .periodo(hace7Dias.format(dtf) + " al " + hoy.format(dtf))
                .totalAcumulado(totalDouble)
                .dataset(dataset)
                .build();
    }

    private static final int HORA_APERTURA = 8;
    private static final int HORA_CIERRE = 20;

    @Override
    @Transactional(readOnly = true)
    public ReporteGraficosDTO obtenerDatosGraficos(String periodo, String fechaInicio, String fechaFin) {
        LocalDateTime[] rango = resolverRango(periodo, fechaInicio, fechaFin);
        LocalDateTime inicio = rango[0];
        LocalDateTime fin = rango[1];

        // Ventas reales (COP) y tiquetes agrupados por hora de venta en SQL
        Map<Integer, BigDecimal> montoPorHora = new TreeMap<>();
        Map<Integer, Long> conteoPorHora = new TreeMap<>();
        for (int h = HORA_APERTURA; h < HORA_CIERRE; h++) {
            montoPorHora.put(h, BigDecimal.ZERO);
            conteoPorHora.put(h, 0L);
        }
        List<Object[]> rawPorHora = ventaRepository.sumVentasPorHoraEnRango(inicio, fin);
        if (rawPorHora != null) {
            for (Object[] row : rawPorHora) {
                if (row == null || row.length < 3 || row[0] == null) {
                    continue;
                }
                int hora = ((Number) row[0]).intValue();
                BigDecimal monto = row[1] instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
                long conteo = row[2] != null ? ((Number) row[2]).longValue() : 0L;
                montoPorHora.merge(hora, monto, BigDecimal::add);
                conteoPorHora.merge(hora, conteo, Long::sum);
            }
        }

        List<ReporteGraficosDTO.VentaPorHoraDTO> ventasPorHora = new ArrayList<>();
        for (Map.Entry<Integer, BigDecimal> e : montoPorHora.entrySet()) {
            ventasPorHora.add(ReporteGraficosDTO.VentaPorHoraDTO.builder()
                    .hora(etiquetaHora(e.getKey()))
                    .ventasCop(e.getValue())
                    .afluencia(conteoPorHora.getOrDefault(e.getKey(), 0L))
                    .build());
        }

        // Evolución semanal (últimos 7 días)
        String[] dias = {"Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom"};
        List<ReporteGraficosDTO.EvolucionSemanalDTO> evolucion = new ArrayList<>();
        GraficoTendenciaDTO semanal = obtenerEvolucionIngresosUltimos7Dias();
        for (DatasetGraficoDTO.PuntoGraficoDTO punto : semanal.dataset().puntos()) {
            LocalDate dia = LocalDate.parse(punto.etiqueta());
            evolucion.add(ReporteGraficosDTO.EvolucionSemanalDTO.builder()
                    .fecha(punto.etiqueta())
                    .etiquetaDia(dias[dia.getDayOfWeek().getValue() - 1])
                    .ingresosCop(BigDecimal.valueOf(punto.valor()))
                    .build());
        }

        // Distribución por método de pago en el mismo rango
        List<ReporteGraficosDTO.DistribucionMetodoPagoDTO> metodos = new ArrayList<>();
        GraficoTendenciaDTO pagos = obtenerDistribucionMetodosPago(inicio, fin);
        for (DatasetGraficoDTO.PuntoGraficoDTO punto : pagos.dataset().puntos()) {
            metodos.add(ReporteGraficosDTO.DistribucionMetodoPagoDTO.builder()
                    .metodo(punto.etiqueta())
                    .etiqueta(etiquetaMetodo(punto.etiqueta()))
                    .montoCop(BigDecimal.valueOf(punto.valor()))
                    .porcentaje(punto.porcentajeRelativo())
                    .build());
        }

        // Evolución semanal real agrupada en semanas del mes en SQL (días 1-7, 8-14, 15-21, 22-fin)
        BigDecimal[] montosSemana = new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        long[] conteosSemana = new long[]{0L, 0L, 0L, 0L};
        List<Object[]> rawDiarioMes = ventaRepository.sumVentasDiariasPorRango(inicio, fin);
        if (rawDiarioMes != null) {
            for (Object[] row : rawDiarioMes) {
                if (row == null || row.length < 5 || row[2] == null) {
                    continue;
                }
                int diaMes = ((Number) row[2]).intValue();
                int idxSemana = Math.min(3, (diaMes - 1) / 7);
                BigDecimal monto = row[3] instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
                long conteo = row[4] != null ? ((Number) row[4]).longValue() : 0L;
                montosSemana[idxSemana] = montosSemana[idxSemana].add(monto);
                conteosSemana[idxSemana] += conteo;
            }
        }
        List<ReporteGraficosDTO.EvolucionMensualDTO> evolucionMensual = new ArrayList<>();
        for (int s = 0; s < 4; s++) {
            evolucionMensual.add(ReporteGraficosDTO.EvolucionMensualDTO.builder()
                    .etiquetaSemana("Sem " + (s + 1))
                    .ingresosCop(montosSemana[s])
                    .afluencia(conteosSemana[s])
                    .build());
        }

        return ReporteGraficosDTO.builder()
                .ventasPorHora(ventasPorHora)
                .evolucionSemanal(evolucion)
                .distribucionMetodosPago(metodos)
                .evolucionMensual(evolucionMensual)
                .build();
    }

    private boolean esVentaValida(Venta venta) {
        return venta.getFechaVenta() != null
                && (venta.getEstadoVenta() == EstadoVenta.PAGADO || venta.getEstadoVenta() == EstadoVenta.COMPLETADA);
    }

    static LocalDateTime[] resolverRango(String periodo, String fechaInicio, String fechaFin) {
        LocalDate hoy = LocalDate.now();
        LocalDateTime finDia = hoy.atTime(java.time.LocalTime.MAX);
        LocalDateTime inicioCustom = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime finCustom = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        if (inicioCustom != null || finCustom != null) {
            return new LocalDateTime[]{
                    inicioCustom != null ? inicioCustom : hoy.atStartOfDay(),
                    finCustom != null ? finCustom : finDia};
        }
        String p = periodo != null ? periodo.trim().toUpperCase() : "HOY";
        return switch (p) {
            case "ULTIMOS_7_DIAS" -> new LocalDateTime[]{hoy.minusDays(6).atStartOfDay(), finDia};
            case "ESTE_MES" -> new LocalDateTime[]{hoy.withDayOfMonth(1).atStartOfDay(), finDia};
            default -> new LocalDateTime[]{hoy.atStartOfDay(), finDia};
        };
    }

    static String etiquetaHora(int h) {
        if (h == 0) return "12am";
        if (h == 12) return "12pm";
        return h < 12 ? h + "am" : (h - 12) + "pm";
    }

    private static String etiquetaMetodo(String metodo) {
        return switch (metodo) {
            case "EFECTIVO" -> "Efectivo";
            case "TARJETA_DEBITO" -> "Tarjeta Débito";
            case "TARJETA_CREDITO" -> "Tarjeta Crédito";
            case "TRANSFERENCIA" -> "Transferencia";
            default -> metodo;
        };
    }
}
