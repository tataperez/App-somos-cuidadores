package com.somoscuidadores.pv.identity.infrastructure.security;

import com.somoscuidadores.pv.identity.domain.model.Role;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Convierte el rol del token en autoridades: {@code ROLE_<rol>} y un permiso por cada uno que concede.
 * Los permisos se derivan del rol en el servidor (no viajan en el token), así un cambio en la matriz de
 * permisos se aplica sin reemitir tokens.
 */
class RoleAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        String roleClaim = jwt.getClaimAsString(JwtAccessTokenIssuer.CLAIM_ROLE);
        if (roleClaim == null) {
            return List.of();
        }
        Role role;
        try {
            role = Role.valueOf(roleClaim);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        role.permissions().forEach(p -> authorities.add(new SimpleGrantedAuthority(p.name())));
        return authorities;
    }
}
