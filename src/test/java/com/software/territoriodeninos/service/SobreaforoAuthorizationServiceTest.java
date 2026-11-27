package com.software.territoriodeninos.service;

import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.Rol;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.repository.UsuarioRepository;
import com.software.territoriodeninos.util.EstadoUsuario;
import com.software.territoriodeninos.util.NombreRol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SobreaforoAuthorizationServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private final SobreaforoAuthorizationService service = new SobreaforoAuthorizationService();

    @Test
    void sobreaforoFallbackEnMemoria_registraVerificaYConsumeUnSoloUso() {
        Usuario operario = Usuario.builder().id(10L).correo("op@tdn.com").build();
        Atraccion atraccion = Atraccion.builder().id(20L).nombre("Trampolín").build();

        assertFalse(service.tieneSobreaforoVigente(null, 10L, 20L));

        service.registrarSobreaforoVigente(null, operario, atraccion, null, "Pico de fila");

        assertTrue(service.tieneSobreaforoVigente(null, 10L, 20L));
        assertTrue(service.consumirSobreaforoVigente(null, 10L, 20L));
        assertFalse(service.consumirSobreaforoVigente(null, 10L, 20L));
        assertFalse(service.tieneSobreaforoVigente(null, 10L, 20L));
    }

    @Test
    void validarCredencialSupervisor_aceptaPinOperativoYCorreoSupervisorValido() {
        Usuario operario = Usuario.builder()
                .id(10L)
                .correo("op@tdn.com")
                .rol(Rol.builder().nombre(NombreRol.OPERARIO).build())
                .estado(EstadoUsuario.ACTIVO)
                .build();
        Usuario coordinador = Usuario.builder()
                .id(2L)
                .correo("coord@tdn.com")
                .password("$2a$hash")
                .rol(Rol.builder().nombre(NombreRol.COORDINADOR).build())
                .estado(EstadoUsuario.ACTIVO)
                .build();

        var porPin = service.validarCredencialSupervisor(
                usuarioRepository, passwordEncoder, "9999", "9999", operario, null
        );
        assertTrue(porPin.valida());
        assertNull(porPin.supervisor());

        when(usuarioRepository.findByCorreo("coord@tdn.com")).thenReturn(Optional.of(coordinador));
        when(passwordEncoder.matches("claveCoord", "$2a$hash")).thenReturn(true);

        var porCorreo = service.validarCredencialSupervisor(
                usuarioRepository, passwordEncoder, "", "claveCoord", operario, "COORD@tdn.com"
        );
        assertTrue(porCorreo.valida());
        assertEquals(coordinador, porCorreo.supervisor());
    }
}
