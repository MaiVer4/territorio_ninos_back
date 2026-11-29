package com.software.territoriodeninos.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.software.territoriodeninos.entity.Atraccion;
import com.software.territoriodeninos.entity.AutorizacionSobreaforo;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.repository.AutorizacionSobreaforoRepository;
import com.software.territoriodeninos.repository.UsuarioRepository;
import com.software.territoriodeninos.util.NombreRol;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Servicio cohesivo encargado de validar credenciales de supervisor y gestionar
 * autorizaciones temporales de sobreaforo (persistidas en BD o en caché Caffeine de fallback).
 */
@Service
public class SobreaforoAuthorizationService {

    public static final long SOBREAFORO_TTL_SECONDS = 300L;
    private static final int MAX_SOBREAFORO_ENTRIES = 1_000;

    public record ValidacionSupervisor(boolean valida, Usuario supervisor) {}

    private final Cache<String, Instant> autorizacionesFallback = Caffeine.newBuilder()
            .expireAfterWrite(SOBREAFORO_TTL_SECONDS, TimeUnit.SECONDS)
            .maximumSize(MAX_SOBREAFORO_ENTRIES)
            .build();

    private String claveSobreaforo(Long usuarioId, Long atraccionId) {
        return usuarioId + ":" + atraccionId;
    }

    public void registrarSobreaforoVigente(
            AutorizacionSobreaforoRepository repository,
            Usuario operario,
            Atraccion atraccion,
            Usuario supervisor,
            String motivo
    ) {
        if (operario == null || operario.getId() == null || atraccion == null || atraccion.getId() == null) {
            return;
        }
        if (repository != null) {
            LocalDateTime ahora = LocalDateTime.now();
            AutorizacionSobreaforo entity = AutorizacionSobreaforo.builder()
                    .operarioId(operario.getId())
                    .atraccionId(atraccion.getId())
                    .supervisorId(supervisor != null ? supervisor.getId() : null)
                    .supervisorCorreo(supervisor != null ? supervisor.getCorreo() : "PIN_OPERATIVO")
                    .motivo(motivo)
                    .fechaAutorizacion(ahora)
                    .expiraEn(ahora.plusSeconds(SOBREAFORO_TTL_SECONDS))
                    .usado(false)
                    .build();
            repository.save(entity);
            return;
        }
        autorizacionesFallback.put(
                claveSobreaforo(operario.getId(), atraccion.getId()),
                Instant.now().plusSeconds(SOBREAFORO_TTL_SECONDS)
        );
    }

    public boolean tieneSobreaforoVigente(
            AutorizacionSobreaforoRepository repository,
            Long usuarioId,
            Long atraccionId
    ) {
        if (usuarioId == null || atraccionId == null) {
            return false;
        }
        if (repository != null) {
            return repository
                    .findFirstByOperarioIdAndAtraccionIdAndUsadoFalseAndExpiraEnAfterOrderByFechaAutorizacionDesc(
                            usuarioId, atraccionId, LocalDateTime.now()
                    )
                    .isPresent();
        }
        String key = claveSobreaforo(usuarioId, atraccionId);
        Instant expiracion = autorizacionesFallback.getIfPresent(key);
        if (expiracion == null) {
            return false;
        }
        if (Instant.now().isAfter(expiracion)) {
            autorizacionesFallback.invalidate(key);
            return false;
        }
        return true;
    }

    public boolean consumirSobreaforoVigente(
            AutorizacionSobreaforoRepository repository,
            Long usuarioId,
            Long atraccionId
    ) {
        if (usuarioId == null || atraccionId == null) {
            return false;
        }
        if (repository != null) {
            LocalDateTime ahora = LocalDateTime.now();
            Optional<AutorizacionSobreaforo> vigente = repository
                    .findFirstByOperarioIdAndAtraccionIdAndUsadoFalseAndExpiraEnAfterOrderByFechaAutorizacionDesc(
                            usuarioId, atraccionId, ahora
                    );
            if (vigente.isEmpty()) {
                return false;
            }
            return repository.consumirSiVigente(vigente.get().getId(), ahora) > 0;
        }
        String key = claveSobreaforo(usuarioId, atraccionId);
        Instant expiracion = autorizacionesFallback.asMap().remove(key);
        return expiracion != null && !Instant.now().isAfter(expiracion);
    }

    public ValidacionSupervisor validarCredencialSupervisor(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            String supervisorPin,
            String pinIngresado,
            Usuario usuarioActual,
            String supervisorCorreo
    ) {
        if (supervisorCorreo != null && !supervisorCorreo.isBlank()) {
            if (passwordEncoder == null) {
                return new ValidacionSupervisor(false, null);
            }
            Optional<Usuario> supOpt = usuarioRepository.findByCorreo(supervisorCorreo.trim().toLowerCase());
            if (supOpt.isEmpty()) {
                return new ValidacionSupervisor(false, null);
            }
            Usuario sup = supOpt.get();
            NombreRol rolSup = sup.getRol() != null ? sup.getRol().getNombre() : null;
            boolean rolValido = NombreRol.ADMINISTRADOR.equals(rolSup) || NombreRol.COORDINADOR.equals(rolSup);
            if (rolValido && sup.estaActivo() && sup.getPassword() != null
                    && passwordEncoder.matches(pinIngresado, sup.getPassword())) {
                return new ValidacionSupervisor(true, sup);
            }
            return new ValidacionSupervisor(false, null);
        }

        if (supervisorPin != null && !supervisorPin.isBlank()) {
            byte[] esperado = supervisorPin.trim().getBytes(StandardCharsets.UTF_8);
            byte[] recibido = pinIngresado.getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(esperado, recibido)) {
                return new ValidacionSupervisor(true, null);
            }
        }

        if (passwordEncoder == null) {
            return new ValidacionSupervisor(false, null);
        }

        NombreRol rolActual = usuarioActual.getRol() != null ? usuarioActual.getRol().getNombre() : null;
        if ((NombreRol.ADMINISTRADOR.equals(rolActual) || NombreRol.COORDINADOR.equals(rolActual))
                && usuarioActual.getPassword() != null
                && passwordEncoder.matches(pinIngresado, usuarioActual.getPassword())) {
            return new ValidacionSupervisor(true, usuarioActual);
        }

        Usuario adminMatch = buscarSupervisorCoincidente(
                usuarioRepository.findByRolNombre(NombreRol.ADMINISTRADOR), passwordEncoder, pinIngresado);
        if (adminMatch != null) {
            return new ValidacionSupervisor(true, adminMatch);
        }
        Usuario coordMatch = buscarSupervisorCoincidente(
                usuarioRepository.findByRolNombre(NombreRol.COORDINADOR), passwordEncoder, pinIngresado);
        if (coordMatch != null) {
            return new ValidacionSupervisor(true, coordMatch);
        }
        return new ValidacionSupervisor(false, null);
    }

    private Usuario buscarSupervisorCoincidente(
            List<Usuario> supervisores,
            PasswordEncoder passwordEncoder,
            String pinIngresado
    ) {
        if (supervisores == null) {
            return null;
        }
        for (Usuario sup : supervisores) {
            if (sup != null && sup.estaActivo() && sup.getPassword() != null
                    && passwordEncoder.matches(pinIngresado, sup.getPassword())) {
                return sup;
            }
        }
        return null;
    }
}
