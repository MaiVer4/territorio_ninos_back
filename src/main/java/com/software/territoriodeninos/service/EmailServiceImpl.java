package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.tienda.ReservaAlquilerItemDTO;
import com.software.territoriodeninos.dto.tienda.ReservaAlquilerResponseDTO;
import com.software.territoriodeninos.dto.tienda.TicketOnlineDTO;
import com.software.territoriodeninos.entity.ConfiguracionParque;
import com.software.territoriodeninos.repository.ConfiguracionParqueRepository;
import com.software.territoriodeninos.util.IngresoTextoFormatter;
import com.software.territoriodeninos.util.MetodoPago;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * Implementación del servicio de envío de correos electrónicos.
 * Clase de alta cohesión: su única responsabilidad es construir y enviar emails.
 */
@Slf4j
@Service
public class EmailServiceImpl implements EmailService {

    private static final Locale LOCALE_CO = new Locale.Builder().setLanguage("es").setRegion("CO").build();

    private final JavaMailSender mailSender;

    @Autowired(required = false)
    private ConfiguracionParqueRepository configuracionParqueRepository;

    public EmailServiceImpl(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    @Async
    public void enviarCorreoRecuperacion(String destinatario, String enlaceRecuperacion) {
        String destinatarioSeguro = sanitizarCabecera(destinatario);
        try {
            SimpleMailMessage mensaje = new SimpleMailMessage();
            mensaje.setTo(destinatarioSeguro);
            mensaje.setSubject("Recuperación de Contraseña - Territorio de Niños");
            mensaje.setText("Hola,\n\nHas solicitado restablecer tu contraseña. " +
                    "Haz clic en el siguiente enlace para continuar (válido por 15 minutos):\n\n" +
                    enlaceRecuperacion + "\n\nSi no fuiste tú, ignora este mensaje.");

            mailSender.send(mensaje);
            log.info("Correo de recuperación enviado exitosamente a: {}", enmascararCorreo(destinatarioSeguro));
        } catch (MailException e) {
            log.error("Error al enviar correo de recuperación a {}: {}", enmascararCorreo(destinatarioSeguro), e.getMessage());
            throw e;
        }
    }

    @Override
    @Async
    public void enviarBoletasCompraOnline(String destinatario, String nombreCliente, String codigoOrden, List<TicketOnlineDTO> tickets) {
        enviarBoletasCompraOnline(destinatario, nombreCliente, codigoOrden, null, null, null, null, tickets);
    }

    @Override
    @Async
    public void enviarBoletasCompraOnline(
            String destinatario,
            String nombreCliente,
            String codigoOrden,
            BigDecimal subtotal,
            BigDecimal impuestos,
            BigDecimal total,
            MetodoPago metodoPago,
            List<TicketOnlineDTO> tickets
    ) {
        String destinatarioSeguro = sanitizarCabecera(destinatario);
        String codigoOrdenSeguro = sanitizarCabecera(codigoOrden);
        try {
            SimpleMailMessage mensaje = new SimpleMailMessage();
            mensaje.setTo(destinatarioSeguro);
            mensaje.setSubject("¡Tus Boletos para Territorio de Niños! - Orden #" + codigoOrdenSeguro);

            StringBuilder sb = new StringBuilder();
            sb.append("¡Hola, ").append(sanitizarCabecera(nombreCliente)).append("!\n\n");
            sb.append("Tu compra ha sido confirmada con éxito. Aquí tienes el resumen de tu factura y tus boletos para ingresar al parque:\n\n");
            sb.append("Código de Orden: ").append(codigoOrdenSeguro).append("\n\n");

            if (total != null || subtotal != null || impuestos != null || metodoPago != null) {
                sb.append("--- RESUMEN DE FACTURA / COMPROBANTE ---\n");
                if (subtotal != null) {
                    sb.append("Subtotal: ").append(formatearMoneda(subtotal)).append(" COP\n");
                }
                if (impuestos != null) {
                    sb.append("Impuestos (IVA): ").append(formatearMoneda(impuestos)).append(" COP\n");
                }
                if (total != null) {
                    sb.append("Total Pagado: ").append(formatearMoneda(total)).append(" COP\n");
                }
                if (metodoPago != null) {
                    sb.append("Medio de Pago: ").append(metodoPago.name()).append("\n");
                }
                sb.append("\n");
            }

            sb.append("--- BOLETOS DIGITALES ADQUIRIDOS ---\n");
            boolean hayDiferidos = false;

            if (tickets != null) {
                for (TicketOnlineDTO t : tickets) {
                    String ingreso = resolverIngresoTexto(t);
                    if (!IngresoTextoFormatter.AHORA.equalsIgnoreCase(ingreso)) {
                        hayDiferidos = true;
                    }
                    sb.append("• ").append(sanitizarCabecera(t.atraccionNombre()))
                      .append(" - Para: ").append(sanitizarCabecera(t.menorNombre()));
                    if (t.menorEdad() != null) {
                        sb.append(" (").append(t.menorEdad()).append(" años)");
                    }
                    sb.append("\n")
                      .append("  Modalidad: ").append(sanitizarCabecera(t.modalidadTexto())).append("\n");
                    if (t.precioUnitario() != null) {
                        sb.append("  Valor: ").append(formatearMoneda(t.precioUnitario())).append(" COP\n");
                    }
                    sb.append("  Ingreso estimado: ").append(ingreso).append("\n")
                      .append("  Código de Redención: ").append(t.uuidCodigo()).append("\n\n");
                }
            }

            if (hayDiferidos) {
                sb.append("* Nota de aforo: Alguna(s) atracción(es) se encuentran con aforo completo; por favor preséntate cerca de la hora aproximada de ingreso indicada en tu comprobante y boletos.\n\n");
            }

            sb.append("Para redimirlos, simplemente presenta tu celular con los códigos QR abiertos en la pantalla ante el operario de cada atracción.\n");
            sb.append("También puedes consultar tus códigos en la web con tu número de documento.\n\n");
            sb.append("¡Que disfruten un día inolvidable en Territorio de Niños!");

            mensaje.setText(sb.toString());
            mailSender.send(mensaje);
            log.info("Correo de boletos de compra online enviado exitosamente a: {} (Orden #{})",
                    enmascararCorreo(destinatarioSeguro), codigoOrdenSeguro);
        } catch (MailException e) {
            log.warn("Aviso: No se pudo enviar el correo de boletos a {} (Orden #{}): {}. La compra se mantiene exitosa.",
                    enmascararCorreo(destinatarioSeguro), codigoOrdenSeguro, e.getMessage());
        }
    }

    @Override
    @Async
    public void enviarConfirmacionReservaAlquiler(ReservaAlquilerResponseDTO reserva) {
        if (reserva == null || !StringUtils.hasText(reserva.correoCliente())) {
            return;
        }
        String destinatarioSeguro = sanitizarCabecera(reserva.correoCliente());
        String codigoSeguro = sanitizarCabecera(reserva.codigoReserva());
        try {
            SimpleMailMessage mensaje = new SimpleMailMessage();
            mensaje.setTo(destinatarioSeguro);
            mensaje.setSubject("Reserva de Alquiler para Fiestas - " + codigoSeguro + " | Territorio de Niños");

            ConfiguracionParque cfg = configuracionParqueRepository != null
                    ? configuracionParqueRepository.findFirstByOrderByIdAsc().orElse(null)
                    : null;
            String marcaComercial = (cfg != null && StringUtils.hasText(cfg.getNombreComercial()))
                    ? sanitizarCabecera(cfg.getNombreComercial())
                    : "Territorio de Niños";
            String esloganParque = (cfg != null && StringUtils.hasText(cfg.getEslogan()))
                    ? sanitizarCabecera(cfg.getEslogan())
                    : "Inflamos tu Diversión";
            String telefonoParque = (cfg != null && StringUtils.hasText(cfg.getTelefono()))
                    ? sanitizarCabecera(cfg.getTelefono())
                    : null;

            StringBuilder sb = new StringBuilder();
            sb.append("¡Hola, ").append(sanitizarCabecera(reserva.nombreCliente())).append("!\n\n");
            sb.append("Hemos recibido tu solicitud de Alquiler para Fiestas en ").append(marcaComercial).append(".\n\n");
            sb.append("Código de Reserva: ").append(codigoSeguro).append("\n");
            sb.append("Estado: ").append(reserva.estado()).append("\n");
            sb.append("Fecha del Evento: ").append(reserva.fechaEvento()).append(" a las ").append(sanitizarCabecera(reserva.horaInicio())).append("\n");
            sb.append("Municipio: ").append(sanitizarCabecera(reserva.municipio())).append(" — Dirección: ").append(sanitizarCabecera(reserva.direccionEvento())).append("\n");
            if (reserva.horasAdicionales() != null && reserva.horasAdicionales() > 0) {
                sb.append("Horas adicionales solicitadas: ").append(reserva.horasAdicionales()).append("\n");
            }
            sb.append("\n--- ATRACCIONES SELECCIONADAS ---\n");
            if (reserva.items() != null) {
                for (ReservaAlquilerItemDTO item : reserva.items()) {
                    sb.append("• ").append(sanitizarCabecera(item.nombrePaquete())).append(" x ").append(item.cantidad());
                    if (item.bajoCotizacion()) {
                        sb.append(" (Bajo cotización)\n");
                    } else {
                        sb.append(" — ").append(formatearMoneda(item.subtotal())).append(" COP\n");
                    }
                }
            }
            sb.append("\n--- RESUMEN ECONÓMICO ---\n");
            sb.append("Total estimado (ítems con tarifa): ").append(formatearMoneda(reserva.totalEstimado())).append(" COP\n");
            sb.append("Monto pagado hoy: ").append(formatearMoneda(reserva.montoPagado())).append(" COP\n");
            sb.append("Saldo pendiente: ").append(formatearMoneda(reserva.saldoPendiente())).append(" COP\n");
            if (reserva.requiereCotizacionTransporte()) {
                sb.append("* Nota: Transporte fuera de Armenia sujeto a cotización adicional.\n");
            }
            if (reserva.requiereCotizacionItems()) {
                sb.append("* Nota: Tu reserva incluye atracciones bajo cotización; nuestro equipo te confirmará el valor final.\n");
            }
            sb.append("\nPuedes consultar el estado de tu reserva en nuestra web con tu código y número de documento.\n");
            if (telefonoParque != null) {
                sb.append("Contacto: ").append(telefonoParque).append("\n");
            }
            sb.append("\n¡Gracias por elegir ").append(marcaComercial).append(" — ").append(esloganParque).append("!");

            mensaje.setText(sb.toString());
            mailSender.send(mensaje);
            log.info("Correo de reserva de alquiler enviado a {} (Reserva #{})",
                    enmascararCorreo(destinatarioSeguro), codigoSeguro);
        } catch (MailException e) {
            log.warn("Aviso: No se pudo enviar el correo de reserva {} a {}: {}.",
                    codigoSeguro, enmascararCorreo(destinatarioSeguro), e.getMessage());
        }
    }

    private String sanitizarCabecera(String valor) {
        if (valor == null) {
            return "";
        }
        return valor.replaceAll("[\\r\\n\\p{Cntrl}]", "").trim();
    }

    private String enmascararCorreo(String correo) {
        if (correo == null || correo.isBlank()) {
            return "***";
        }
        int arroba = correo.indexOf('@');
        if (arroba <= 1) {
            return "***" + (arroba >= 0 ? correo.substring(arroba) : "");
        }
        return correo.charAt(0) + "***" + correo.substring(arroba);
    }

    private String resolverIngresoTexto(TicketOnlineDTO t) {
        if (t == null) {
            return IngresoTextoFormatter.AHORA;
        }
        if (StringUtils.hasText(t.ingresoTexto())) {
            return t.ingresoTexto().trim();
        }
        if (t.horaIngresoEstimada() != null) {
            return IngresoTextoFormatter.texto(t.horaIngresoEstimada(), null);
        }
        return IngresoTextoFormatter.AHORA;
    }

    private String formatearMoneda(BigDecimal valor) {
        if (valor == null) {
            return "$ 0";
        }
        NumberFormat nf = NumberFormat.getNumberInstance(LOCALE_CO);
        nf.setMaximumFractionDigits(0);
        nf.setMinimumFractionDigits(0);
        return "$ " + nf.format(valor);
    }
}
