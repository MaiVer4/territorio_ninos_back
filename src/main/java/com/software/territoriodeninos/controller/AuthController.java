package com.software.territoriodeninos.controller;

import com.software.territoriodeninos.dto.AuthResponseDTO;
import com.software.territoriodeninos.dto.LoginRequestDTO;
import com.software.territoriodeninos.dto.ForgotPasswordRequest;
import com.software.territoriodeninos.dto.ResetPasswordRequest;
import com.software.territoriodeninos.security.LoginAttemptService;
import com.software.territoriodeninos.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController implements AuthApi {

    private static final int MAX_LOGIN_IP_POR_VENTANA = 25;
    private static final int MAX_RESET_IP_POR_VENTANA = 10;

    private final AuthService authService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private LoginAttemptService loginAttemptService;

    // =========================================================================
    // LOGIN
    // =========================================================================
    @Override
    @PostMapping("/login")
    public ResponseEntity<AuthResponseDTO> login(@Valid @RequestBody LoginRequestDTO loginRequestDTO) {
        if (loginAttemptService != null) {
            loginAttemptService.verificarLimiteIp(obtenerClientIp(), "auth:login", MAX_LOGIN_IP_POR_VENTANA);
        }
        AuthResponseDTO response = authService.login(loginRequestDTO);
        return ResponseEntity.ok(response);
    }

    // =========================================================================
    // RECUPERACIÓN DE CONTRASEÑA — PASO 1
    // =========================================================================
    @Override
    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        if (loginAttemptService != null) {
            loginAttemptService.verificarLimiteIp(obtenerClientIp(), "auth:reset", MAX_RESET_IP_POR_VENTANA);
        }
        authService.generarTokenRecuperacion(request.getEmail());
        // Siempre devolvemos OK para no revelar qué correos están registrados
        return ResponseEntity.ok(java.util.Map.of("mensaje", "Si el correo existe, se enviará un enlace de recuperación."));
    }

    private String obtenerClientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            if (req != null) {
                return req.getRemoteAddr();
            }
        }
        return null;
    }

    // =========================================================================
    // RECUPERACIÓN DE CONTRASEÑA — PASO 2
    // =========================================================================
    @Override
    @PatchMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.cambiarContrasena(request.getToken(), request.getNuevaContrasena());
        return ResponseEntity.ok(java.util.Map.of("mensaje", "Contraseña actualizada exitosamente."));
    }

    // =========================================================================
    // LOGOUT
    // =========================================================================
    @Override
    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        authService.cerrarSesion(authHeader);
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        return ResponseEntity.ok(java.util.Map.of("mensaje", "Sesión cerrada exitosamente."));
    }
}
