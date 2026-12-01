package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.AuthResponseDTO;
import com.software.territoriodeninos.dto.LoginRequestDTO;
import com.software.territoriodeninos.entity.PasswordResetToken;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.CuentaBloqueadaException;
import com.software.territoriodeninos.exception.CuentaInactivaException;
import com.software.territoriodeninos.exception.CredencialesInvalidasException;
import com.software.territoriodeninos.exception.TokenInvalidoException;
import com.software.territoriodeninos.repository.AsignacionOperarioRepository;
import com.software.territoriodeninos.repository.PasswordResetTokenRepository;
import com.software.territoriodeninos.repository.TurnoCajaRepository;
import com.software.territoriodeninos.repository.UsuarioRepository;
import com.software.territoriodeninos.security.JwtUtil;
import com.software.territoriodeninos.security.LoginAttemptService;
import com.software.territoriodeninos.security.TokenBlacklistService;
import com.software.territoriodeninos.security.WebSocketSessionRegistry;
import com.software.territoriodeninos.util.EstadoAsignacion;
import com.software.territoriodeninos.util.EstadoTurnoCaja;
import com.software.territoriodeninos.util.EstadoUsuario;
import com.software.territoriodeninos.util.HashUtil;
import com.software.territoriodeninos.util.NombreRol;
import com.software.territoriodeninos.util.TransaccionUtil;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementación del servicio de autenticación.
 * Responsabilidad única: gestionar el flujo de autenticación (login) y
 * la orquestación de la recuperación de contraseña.
 * El envío de emails se delega al {@link EmailService} (DIP/SRP).
 */
@Slf4j
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UsuarioRepository usuarioRepository;
    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetTokenRepository tokenRepository;
    private final EmailService emailService;
    private final LoginAttemptService loginAttemptService;
    private final TokenBlacklistService tokenBlacklistService;
    private final TurnoCajaRepository turnoCajaRepository;
    private final AsignacionOperarioRepository asignacionOperarioRepository;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private WebSocketSessionRegistry webSocketSessionRegistry;

    @Value("${app.frontend.public-url:${app.frontend.url:http://localhost:4200}}")
    private String frontendUrl;

    @Override
    public AuthResponseDTO login(LoginRequestDTO loginRequestDTO) {
        String correo = loginRequestDTO.getCorreo() != null
                ? loginRequestDTO.getCorreo().trim().toLowerCase()
                : "";
        log.info("Intento de login para: {}", correo);

        if (loginAttemptService.isBlocked(correo)) {
            long minutos = loginAttemptService.getRemainingLockoutMinutes(correo);
            log.warn("Login bloqueado por fuerza bruta para: {} ({} minutos restantes)", correo, minutos);
            throw new CuentaBloqueadaException(
                    "Cuenta bloqueada temporalmente por múltiples intentos fallidos. Intente en " + minutos + " minutos.");
        }

        Usuario usuario = usuarioRepository.findByCorreo(correo).orElse(null);
        if (usuario == null) {
            log.warn("Login fallido: usuario no encontrado - {}", correo);
            loginAttemptService.loginFailed(correo);
            throw new CredencialesInvalidasException("Correo o contraseña incorrectos");
        }

        if (!passwordEncoder.matches(loginRequestDTO.getPassword(), usuario.getPassword())) {
            log.warn("Login fallido: contraseña incorrecta para - {}", correo);
            loginAttemptService.loginFailed(correo);
            throw new CredencialesInvalidasException("Correo o contraseña incorrectos");
        }

        if (usuario.getEstado() != EstadoUsuario.ACTIVO) {
            log.warn("Login fallido: cuenta inactiva - {}", correo);
            throw new CuentaInactivaException(
                    "Su cuenta ha sido desactivada. Por favor, comuníquese con el administrador.");
        }

        if (usuario.getRol() == null || usuario.getRol().getNombre() == null) {
            log.error("Usuario {} tiene rol nulo en la base de datos", usuario.getId());
            throw new CredencialesInvalidasException("Error de configuración del usuario. Contacte al administrador.");
        }

        loginAttemptService.loginSucceeded(correo);

        String nombreRol = usuario.getRol().getNombre().name();
        String token = jwtUtil.generarToken(usuario);

        log.info("Login exitoso para: {}", correo);

        return AuthResponseDTO.builder()
                .token(token)
                .tipoToken("Bearer")
                .id(usuario.getId())
                .nombre(usuario.getNombre())
                .correo(usuario.getCorreo())
                .rol(nombreRol)
                .build();
    }

    @Override
    @Transactional
    public void generarTokenRecuperacion(String correo) {
        String correoNormalizado = correo != null ? correo.trim().toLowerCase() : "";
        String rateKey = "reset:" + correoNormalizado;
        if (!correoNormalizado.isEmpty() && loginAttemptService.isBlocked(rateKey)) {
            log.warn("Solicitudes repetidas de recuperación bloqueadas temporalmente para: {}", correoNormalizado);
            return;
        }
        if (!correoNormalizado.isEmpty()) {
            loginAttemptService.loginFailed(rateKey);
        }

        Optional<Usuario> usuarioOpt = usuarioRepository.findByCorreoAndEstado(correoNormalizado, EstadoUsuario.ACTIVO);

        if (usuarioOpt.isPresent()) {
            Usuario usuario = usuarioOpt.get();
            tokenRepository.deleteByUsuarioId(usuario.getId());

            String tokenPlano = UUID.randomUUID().toString();
            String tokenHash = sha256Hex(tokenPlano);

            PasswordResetToken resetToken = new PasswordResetToken();
            resetToken.setToken(tokenHash);
            resetToken.setUsuario(usuario);
            resetToken.setFechaExpiracion(LocalDateTime.now().plusMinutes(15));

            tokenRepository.save(resetToken);

            String baseUrl = resolverBaseUrlFrontend();
            String resetUrl = baseUrl + "/reset-password?token=" + tokenPlano;
            final String destinoCorreo = usuario.getCorreo();
            TransaccionUtil.ejecutarDespuesDeCommit(() -> {
                try {
                    emailService.enviarCorreoRecuperacion(destinoCorreo, resetUrl);
                    log.info("Token de recuperación enviado de forma asíncrona para: {}", correoNormalizado);
                } catch (MailException e) {
                    log.warn("No se pudo enviar el correo de recuperación a {}: {}", correoNormalizado, e.getMessage());
                }
            });
        } else {
            log.warn("Solicitud de recuperación para correo inexistente o inactivo: {}", correoNormalizado);
        }
    }

    private String resolverBaseUrlFrontend() {
        if (frontendUrl == null || frontendUrl.isBlank()) {
            return "http://localhost:4200";
        }
        String primera = frontendUrl.split(",")[0].trim();
        return primera.endsWith("/") ? primera.substring(0, primera.length() - 1) : primera;
    }

    @Override
    @Transactional
    public void cambiarContrasena(String token, String nuevaContrasena) {
        String tokenHash = sha256Hex(token);
        PasswordResetToken resetToken = tokenRepository.findByToken(tokenHash)
                .orElseThrow(() -> new TokenInvalidoException("Token inválido o no existe"));

        if (resetToken.isExpired()) {
            tokenRepository.delete(resetToken);
            log.warn("Intento de uso de token expirado");
            throw new TokenInvalidoException("El token ha expirado. Solicite uno nuevo.");
        }

        Usuario usuario = resetToken.getUsuario();
        usuario.setPassword(passwordEncoder.encode(nuevaContrasena));
        tokenBlacklistService.revocarTokensEmitidosAntesDeAhora(usuario.getCorreo());

        tokenRepository.delete(resetToken);
        log.info("Contraseña actualizada exitosamente para usuario ID: {}", usuario.getId());
    }

    @Override
    @Scheduled(cron = "0 0 3 * * ?")
    @Transactional
    public void purgarTokensExpirados() {
        tokenRepository.deleteByFechaExpiracionBefore(LocalDateTime.now());
        log.info("Purga de tokens de recuperación expirados ejecutada exitosamente.");
    }

    @Override
    @Transactional
    public void cerrarSesion(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return;
        }
        String token = jwtUtil.extraerTokenDelHeader(authHeader);
        if (token == null || token.isBlank()) {
            return;
        }

        String correo = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            correo = auth.getName();
        } else {
            try {
                correo = jwtUtil.extraerCorreo(token);
            } catch (Exception e) {
                log.debug("No se pudo extraer el correo del token: {}", e.getMessage());
            }
        }

        if (correo != null) {
            Usuario usuario = usuarioRepository.findByCorreo(correo).orElse(null);
            if (usuario != null && usuario.getRol() != null && usuario.getRol().getNombre() == NombreRol.TAQUILLERO) {
                if (turnoCajaRepository.findFirstByUsuarioIdAndEstadoOrderByFechaAperturaDesc(usuario.getId(), EstadoTurnoCaja.ABIERTO).isPresent()) {
                    throw new ConflictoException("No puedes cerrar sesión teniendo una caja activa sin cerrar.");
                }
            }
            if (usuario != null && usuario.getRol() != null && usuario.getRol().getNombre() == NombreRol.OPERARIO
                    && asignacionOperarioRepository != null) {
                asignacionOperarioRepository.findByUsuarioIdAndEstado(usuario.getId(), EstadoAsignacion.ACTIVA)
                        .ifPresent(asignacion -> {
                            asignacion.setEstado(EstadoAsignacion.FINALIZADA);
                            asignacion.setHoraFin(LocalDateTime.now());
                            asignacionOperarioRepository.save(asignacion);
                            log.info("Estación activa del operario {} liberada al cerrar sesión", usuario.getCorreo());
                        });
            }
        }

        tokenBlacklistService.revocar(token);
        if (correo != null && webSocketSessionRegistry != null) {
            final String correoDesconectar = correo;
            TransaccionUtil.ejecutarDespuesDeCommit(() -> webSocketSessionRegistry.desconectarUsuario(correoDesconectar));
        }
        log.info("Token JWT revocado en logout");
    }

    private String sha256Hex(String input) {
        return HashUtil.sha256Hex(input);
    }
}
