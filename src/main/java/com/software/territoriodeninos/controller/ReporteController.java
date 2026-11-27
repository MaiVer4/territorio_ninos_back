package com.software.territoriodeninos.controller;

import com.software.territoriodeninos.dto.ReporteGraficosDTO;
import com.software.territoriodeninos.dto.DetalleTurnoAuditadoDTO;
import com.software.territoriodeninos.dto.GraficoTendenciaDTO;
import com.software.territoriodeninos.dto.ReporteTurnoDTO;
import com.software.territoriodeninos.dto.RotacionAtraccionDTO;
import com.software.territoriodeninos.service.ConciliacionTurnoService;
import com.software.territoriodeninos.service.EstadisticasReporteService;
import com.software.territoriodeninos.service.ExportacionReporteService;
import com.software.territoriodeninos.util.FechaParametroUtil;
import com.software.territoriodeninos.util.PaginacionUtil;
import com.software.territoriodeninos.util.TipoReporteExportacion;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/reportes")
@RequiredArgsConstructor
public class ReporteController implements ReporteApi {

    private final ConciliacionTurnoService conciliacionTurnoService;
    private final ExportacionReporteService exportacionReporteService;
    private final EstadisticasReporteService estadisticasReporteService;

    @Override
    @GetMapping("/turnos")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<List<ReporteTurnoDTO>> obtenerReporteTurnos(
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin,
            @RequestParam(required = false) Long usuarioId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        List<ReporteTurnoDTO> reporte = conciliacionTurnoService.obtenerReporteTurnos(inicio, fin, usuarioId);
        return PaginacionUtil.responderPaginado(reporte, page, size);
    }

    @Override
    @GetMapping("/turnos/{id}/detalle")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<DetalleTurnoAuditadoDTO> obtenerDetalleTurno(
            @PathVariable Long id
    ) {
        DetalleTurnoAuditadoDTO detalle = conciliacionTurnoService.obtenerDetalleTurno(id);
        return ResponseEntity.ok(detalle);
    }

    @Override
    @GetMapping("/rotacion-atracciones")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<List<RotacionAtraccionDTO>> obtenerRotacionAtracciones(
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin,
            @RequestParam(required = false, defaultValue = "MENSUAL") String periodo,
            @RequestParam(required = false, defaultValue = "USOS") String criterioOrden,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        List<RotacionAtraccionDTO> rotacion = conciliacionTurnoService.obtenerRotacionAtracciones(
                inicio,
                fin,
                periodo,
                criterioOrden
        );
        return PaginacionUtil.responderPaginado(rotacion, page, size);
    }

    @Override
    @GetMapping("/exportar/pdf")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<byte[]> exportarPdf(
            @RequestParam(required = false, defaultValue = "TURNOS") String tipoReporte,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin,
            @RequestParam(required = false) Long usuarioId,
            @RequestParam(required = false) Long atraccionId
    ) {
        TipoReporteExportacion tipo = TipoReporteExportacion.fromString(tipoReporte);
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        byte[] pdfBytes = exportacionReporteService.exportarPdf(tipo.name(), inicio, fin, usuarioId, atraccionId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("reporte_" + tipo.name().toLowerCase() + ".pdf")
                .build());
        return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
    }

    @Override
    @GetMapping("/exportar/csv")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<byte[]> exportarCsv(
            @RequestParam(required = false, defaultValue = "TURNOS") String tipoReporte,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin,
            @RequestParam(required = false) Long usuarioId,
            @RequestParam(required = false) Long atraccionId
    ) {
        TipoReporteExportacion tipo = TipoReporteExportacion.fromString(tipoReporte);
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        byte[] csvBytes = exportacionReporteService.exportarCsv(tipo.name(), inicio, fin, usuarioId, atraccionId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("text/csv; charset=UTF-8"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("reporte_" + tipo.name().toLowerCase() + ".csv")
                .build());
        return new ResponseEntity<>(csvBytes, headers, HttpStatus.OK);
    }

    @Override
    @GetMapping("/graficos/horas-pico")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<GraficoTendenciaDTO> obtenerHorasPico(
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin
    ) {
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        GraficoTendenciaDTO grafico = estadisticasReporteService.obtenerHorasPico(inicio, fin);
        return ResponseEntity.ok(grafico);
    }

    @Override
    @GetMapping("/graficos/metodos-pago")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<GraficoTendenciaDTO> obtenerMetodosPago(
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin
    ) {
        LocalDateTime inicio = FechaParametroUtil.parseInicio(fechaInicio, "fechaInicio");
        LocalDateTime fin = FechaParametroUtil.parseFin(fechaFin, "fechaFin");
        GraficoTendenciaDTO grafico = estadisticasReporteService.obtenerDistribucionMetodosPago(inicio, fin);
        return ResponseEntity.ok(grafico);
    }

    @Override
    @GetMapping("/graficos/evolucion-ingresos")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<GraficoTendenciaDTO> obtenerEvolucionIngresos() {
        GraficoTendenciaDTO grafico = estadisticasReporteService.obtenerEvolucionIngresosUltimos7Dias();
        return ResponseEntity.ok(grafico);
    }

    @GetMapping("/graficos")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'ADMIN')")
    public ResponseEntity<ReporteGraficosDTO> obtenerDatosGraficos(
            @RequestParam(required = false, defaultValue = "HOY") String periodo,
            @RequestParam(required = false) String fechaInicio,
            @RequestParam(required = false) String fechaFin
    ) {
        return ResponseEntity.ok(estadisticasReporteService.obtenerDatosGraficos(periodo, fechaInicio, fechaFin));
    }
}
