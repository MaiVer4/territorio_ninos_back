package com.software.territoriodeninos.service;

import com.software.territoriodeninos.dto.ChangePasswordRequest;
import com.software.territoriodeninos.dto.UsuarioRegistroDTO;
import com.software.territoriodeninos.dto.UsuarioResponseDTO;
import com.software.territoriodeninos.dto.UsuarioUpdateDTO;
import com.software.territoriodeninos.entity.Rol;
import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.exception.ConflictoException;
import com.software.territoriodeninos.exception.RecursoNoEncontradoException;
import com.software.territoriodeninos.mapper.UsuarioMapper;
import com.software.territoriodeninos.repository.RolRepository;
import com.software.territoriodeninos.repository.UsuarioRepository;
import com.software.territoriodeninos.util.EstadoUsuario;
import com.software.territoriodeninos.util.NombreRol;
import com.software.territoriodeninos.util.TransaccionUtil;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class UsuarioServiceImpl implements UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final PasswordEncoder passwordEncoder;
    private final UsuarioMapper usuarioMapper;
    private final com.software.territoriodeninos.repository.AsignacionOperarioRepository asignacionRepository;
    private final com.software.territoriodeninos.repository.PasswordResetTokenRepository tokenRepository;
    private final com.software.territoriodeninos.repository.TurnoCajaRepository turnoCajaRepository;
    private final com.software.territoriodeninos.security.TokenBlacklistService tokenBlacklistService;

    @Setter(onMethod_ = {@Autowired(required = false)})
    private com.software.territoriodeninos.security.WebSocketSessionRegistry webSocketSessionRegistry;

    @Override
    public UsuarioResponseDTO registrar(UsuarioRegistroDTO registroDTO) {
        String correoNormalizado = normalizarCorreo(registroDTO.getCorreo());
        if (usuarioRepository.existsByCorreo(correoNormalizado)) {
            throw new ConflictoException("El correo " + correoNormalizado + " ya está registrado");
        }

        NombreRol nombreRolEnum = parseRol(registroDTO.getNombreRol());

        Rol rol = rolRepository.findByNombre(nombreRolEnum)
                .orElseThrow(() -> new RecursoNoEncontradoException("Rol " + registroDTO.getNombreRol() + " no encontrado"));

        Usuario usuario = new Usuario(
                registroDTO.getNombre().trim(),
                correoNormalizado,
                passwordEncoder.encode(registroDTO.getPassword()),
                rol
        );

        tokenBlacklistService.desbloquearUsuario(correoNormalizado);
        return usuarioMapper.toResponseDTO(usuarioRepository.save(usuario));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UsuarioResponseDTO> obtenerTodos() {
        return usuarioRepository.findAll()
                .stream()
                .map(usuarioMapper::toResponseDTO)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public UsuarioResponseDTO obtenerPorId(Long id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean tieneAuth = auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal());
        boolean esAdmin = tieneAuth && auth.getAuthorities() != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMINISTRADOR".equals(a.getAuthority()));
        if (tieneAuth && !esAdmin) {
            Usuario actual = usuarioRepository.findByCorreo(normalizarCorreo(auth.getName())).orElse(null);
            if (actual != null && !actual.getId().equals(id)) {
                throw new AccessDeniedException("No tiene permisos para consultar el perfil de otro usuario.");
            }
        }

        Usuario usuario = findUsuarioById(id);

        if (tieneAuth && !esAdmin
                && (usuario.getCorreo() == null || !usuario.getCorreo().equalsIgnoreCase(auth.getName()))) {
            throw new AccessDeniedException("No tiene permisos para consultar el perfil de otro usuario.");
        }

        if (!usuario.estaActivo()) {
            throw new RecursoNoEncontradoException("Usuario inactivo con ID " + id);
        }

        return usuarioMapper.toResponseDTO(usuario);
    }

    @Override
    @Transactional(readOnly = true)
    public UsuarioResponseDTO obtenerPorCorreo(String correo) {
        String correoNormalizado = normalizarCorreo(correo);
        Usuario usuario = usuarioRepository.findByCorreoAndEstado(correoNormalizado, EstadoUsuario.ACTIVO)
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Usuario con correo " + correoNormalizado + " no encontrado o está inactivo"));

        return usuarioMapper.toResponseDTO(usuario);
    }

    @Override
    public UsuarioResponseDTO actualizar(Long id, UsuarioUpdateDTO updateDTO) {
        Usuario usuario = findUsuarioById(id);

        verificarPermisosModificacion(usuario, false);

        String correoAnterior = usuario.getCorreo();
        boolean cambioCorreo = false;

        if (StringUtils.hasText(updateDTO.getNombre())) {
            usuario.setNombre(updateDTO.getNombre().trim());
        }

        if (StringUtils.hasText(updateDTO.getCorreo())) {
            String nuevoCorreo = normalizarCorreo(updateDTO.getCorreo());
            if (!usuario.getCorreo().equalsIgnoreCase(nuevoCorreo) &&
                    usuarioRepository.existsByCorreo(nuevoCorreo)) {
                throw new ConflictoException("El correo " + nuevoCorreo + " ya está en uso");
            }
            if (!usuario.getCorreo().equalsIgnoreCase(nuevoCorreo)) {
                usuario.setCorreo(nuevoCorreo);
                cambioCorreo = true;
            }
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean esAdmin = auth != null && auth.getAuthorities() != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMINISTRADOR"));

        if (StringUtils.hasText(updateDTO.getEstado())) {
            if (!esAdmin) {
                throw new AccessDeniedException("Solo un administrador puede modificar el estado de un usuario");
            }
            EstadoUsuario nuevoEstado;
            try {
                nuevoEstado = EstadoUsuario.valueOf(updateDTO.getEstado().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ConflictoException("Estado inválido: " + updateDTO.getEstado());
            }
            if (nuevoEstado != EstadoUsuario.ACTIVO) {
                verificarNoEsUltimoAdminNiPropio(usuario);
            }
            if (nuevoEstado != usuario.getEstado()) {
                usuario.setEstado(nuevoEstado);
                if (nuevoEstado == EstadoUsuario.ACTIVO) {
                    tokenBlacklistService.desbloquearUsuario(usuario.getCorreo());
                } else {
                    tokenBlacklistService.bloquearUsuario(usuario.getCorreo());
                    desconectarWs(usuario.getCorreo());
                }
            }
        }

        if (StringUtils.hasText(updateDTO.getRol())) {
            if (!esAdmin) {
                throw new AccessDeniedException("Solo un administrador puede asignar o modificar roles");
            }
            NombreRol nombreRolEnum = parseRol(updateDTO.getRol());
            Rol rol = rolRepository.findByNombre(nombreRolEnum)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Rol " + updateDTO.getRol() + " no encontrado"));
            if (nombreRolEnum != NombreRol.ADMINISTRADOR) {
                verificarNoEsUltimoAdminNiPropio(usuario);
            }
            if (usuario.getRol() == null || usuario.getRol().getNombre() != nombreRolEnum) {
                usuario.setRol(rol);
                tokenBlacklistService.revocarTokensEmitidosAntesDeAhora(usuario.getCorreo());
                desconectarWs(usuario.getCorreo());
            }
        }

        if (cambioCorreo) {
            tokenBlacklistService.revocarTokensEmitidosAntesDeAhora(correoAnterior);
            tokenBlacklistService.revocarTokensEmitidosAntesDeAhora(usuario.getCorreo());
            desconectarWs(correoAnterior);
            desconectarWs(usuario.getCorreo());
            if (usuario.getEstado() != EstadoUsuario.ACTIVO) {
                tokenBlacklistService.desbloquearUsuario(correoAnterior);
                tokenBlacklistService.bloquearUsuario(usuario.getCorreo());
            } else {
                tokenBlacklistService.desbloquearUsuario(usuario.getCorreo());
            }
        }

        return usuarioMapper.toResponseDTO(usuario);
    }

    private String normalizarCorreo(String correo) {
        return correo != null ? correo.trim().toLowerCase() : "";
    }

    @Override
    public void cambiarPassword(Long id, ChangePasswordRequest request) {
        Usuario usuario = findUsuarioById(id);

        verificarPermisosModificacion(usuario, true);

        if (!passwordEncoder.matches(request.getPasswordActual(), usuario.getPassword())) {
            throw new ConflictoException("La contraseña actual es incorrecta");
        }

        usuario.setPassword(passwordEncoder.encode(request.getNuevaContrasena()));
        tokenBlacklistService.revocarTokensEmitidosAntesDeAhora(usuario.getCorreo());
    }

    @Override
    public UsuarioResponseDTO inactivar(Long id) {
        Usuario usuario = findUsuarioById(id);
        verificarNoEsUltimoAdminNiPropio(usuario);
        usuario.inactivar();
        tokenBlacklistService.bloquearUsuario(usuario.getCorreo());
        desconectarWs(usuario.getCorreo());
        return usuarioMapper.toResponseDTO(usuario);
    }

    private void desconectarWs(String correo) {
        if (correo != null && webSocketSessionRegistry != null) {
            final String correoFinal = correo;
            TransaccionUtil.ejecutarDespuesDeCommit(() -> webSocketSessionRegistry.desconectarUsuario(correoFinal));
        }
    }

    @Override
    public UsuarioResponseDTO activar(Long id) {
        Usuario usuario = findUsuarioById(id);
        usuario.setEstado(EstadoUsuario.ACTIVO);
        tokenBlacklistService.desbloquearUsuario(usuario.getCorreo());
        log.info("Usuario {} reactivado", usuario.getCorreo());
        return usuarioMapper.toResponseDTO(usuario);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UsuarioResponseDTO> obtenerPorRol(String rol) {
        NombreRol nombreRolEnum = parseRol(rol);
        return usuarioRepository.findByRolNombre(nombreRolEnum).stream()
                .map(usuarioMapper::toResponseDTO)
                .toList();
    }

    @Override
    public void eliminar(Long id) {
        Usuario usuario = findUsuarioById(id);
        verificarNoEsUltimoAdminNiPropio(usuario);
        if (asignacionRepository.existsByUsuarioId(id)) {
            throw new ConflictoException(
                    "El usuario tiene historial de asignaciones y no puede eliminarse. Use la opción de inactivar.");
        }
        if (turnoCajaRepository.existsByUsuarioId(id)) {
            throw new ConflictoException(
                    "El usuario tiene historial de turnos de caja y no puede eliminarse por trazabilidad financiera. Use la opción de inactivar.");
        }
        String correo = usuario.getCorreo();
        tokenRepository.deleteByUsuarioId(id);
        usuarioRepository.delete(usuario);
        tokenBlacklistService.bloquearUsuario(correo);
    }

    // --- Métodos Privados Auxiliares ---

    /**
     * Impide que un administrador se inactive/elimine/degrade a sí mismo
     * o que el sistema quede sin ningún administrador activo.
     */
    private void verificarNoEsUltimoAdminNiPropio(Usuario usuarioTarget) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && usuarioTarget.getCorreo() != null
                && usuarioTarget.getCorreo().equalsIgnoreCase(auth.getName())) {
            throw new ConflictoException("No puedes inactivar, eliminar o quitar el rol de administrador a tu propia cuenta");
        }
        boolean esAdminActivo = usuarioTarget.estaActivo()
                && usuarioTarget.getRol() != null
                && usuarioTarget.getRol().getNombre() == NombreRol.ADMINISTRADOR;
        if (esAdminActivo
                && usuarioRepository.countByRolNombreAndEstado(NombreRol.ADMINISTRADOR, EstadoUsuario.ACTIVO) <= 1) {
            throw new ConflictoException("No se puede dejar el sistema sin administradores activos");
        }
    }

    private Usuario findUsuarioById(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario con ID " + id + " no encontrado"));
    }

    private NombreRol parseRol(String rol) {
        try {
            return NombreRol.valueOf(rol.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ConflictoException("Rol inválido: " + rol);
        }
    }

    private void verificarPermisosModificacion(Usuario usuarioTarget, boolean soloMismoUsuario) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new AccessDeniedException("No autenticado");
        }
        String correoAutenticado = auth.getName();
        if (usuarioTarget.getCorreo().equalsIgnoreCase(correoAutenticado)) {
            return;
        }
        if (soloMismoUsuario) {
            throw new AccessDeniedException("Solo puedes modificar tu propia contraseña");
        }
        boolean esAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMINISTRADOR"));
        if (!esAdmin) {
            throw new AccessDeniedException("Privilegios insuficientes para modificar a otro usuario");
        }
    }
}
