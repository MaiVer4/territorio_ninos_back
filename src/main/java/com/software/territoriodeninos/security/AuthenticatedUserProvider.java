package com.software.territoriodeninos.security;

import com.software.territoriodeninos.entity.Usuario;
import com.software.territoriodeninos.repository.UsuarioRepository;
import com.software.territoriodeninos.util.EstadoUsuario;
import com.software.territoriodeninos.util.NombreRol;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class AuthenticatedUserProvider {

    private final UsuarioRepository usuarioRepository;

    public Optional<Usuario> resolverUsuario(Authentication auth) {
        Authentication effectiveAuth = auth != null ? auth : SecurityContextHolder.getContext().getAuthentication();
        if (effectiveAuth != null && effectiveAuth.isAuthenticated() && !"anonymousUser".equals(effectiveAuth.getPrincipal())) {
            String nombre = effectiveAuth.getName();
            if (nombre == null || nombre.isBlank()) {
                return Optional.empty();
            }
            return usuarioRepository.findByCorreo(nombre)
                    .filter(u -> u.getEstado() == null || EstadoUsuario.ACTIVO.equals(u.getEstado()));
        }
        return Optional.empty();
    }

    /**
     * Resuelve de manera fail-closed el usuario activo en sesión.
     * Lanza AccessDeniedException si no hay sesión autenticada o si el usuario no existe o está inactivo.
     */
    public Usuario requerirUsuarioActivo(Authentication auth) {
        Authentication effectiveAuth = auth != null ? auth : SecurityContextHolder.getContext().getAuthentication();
        if (effectiveAuth == null || !effectiveAuth.isAuthenticated()
                || "anonymousUser".equals(effectiveAuth.getPrincipal())
                || effectiveAuth.getName() == null || effectiveAuth.getName().isBlank()) {
            throw new AccessDeniedException("Sesión autenticada requerida.");
        }
        Usuario usuario = usuarioRepository.findByCorreo(effectiveAuth.getName())
                .orElseThrow(() -> new AccessDeniedException("Usuario autenticado no encontrado o sesión revocada."));
        if (EstadoUsuario.INACTIVO.equals(usuario.getEstado())) {
            throw new AccessDeniedException("La cuenta autenticada se encuentra inactiva.");
        }
        return usuario;
    }

    public boolean tieneRol(Usuario usuario, NombreRol rol) {
        return usuario != null && rol != null
                && usuario.getRol() != null
                && rol.equals(usuario.getRol().getNombre());
    }
}
