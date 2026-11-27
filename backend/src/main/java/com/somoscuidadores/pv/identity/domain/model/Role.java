package com.somoscuidadores.pv.identity.domain.model;

import static com.somoscuidadores.pv.identity.domain.model.Permission.AGENDA_PROPIA;
import static com.somoscuidadores.pv.identity.domain.model.Permission.CALENDARIO_VER_TODO;
import static com.somoscuidadores.pv.identity.domain.model.Permission.CLIENTES_GESTIONAR;
import static com.somoscuidadores.pv.identity.domain.model.Permission.SERVICIOS_GESTIONAR;
import static com.somoscuidadores.pv.identity.domain.model.Permission.TRABAJADORES_GESTIONAR;

import java.util.EnumSet;
import java.util.Set;

/**
 * Roles (decisión D4: códigos en español) y su matriz de permisos (decisión D7):
 * el COORDINADOR gestiona la operación diaria; usuarios, tarifas, liquidaciones y auditoría
 * quedan reservados al ADMINISTRADOR. El TRABAJADOR solo accede a su propia agenda.
 */
public enum Role {
    ADMINISTRADOR(EnumSet.allOf(Permission.class)),
    COORDINADOR(EnumSet.of(CLIENTES_GESTIONAR, TRABAJADORES_GESTIONAR, SERVICIOS_GESTIONAR, CALENDARIO_VER_TODO)),
    TRABAJADOR(EnumSet.of(AGENDA_PROPIA));

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = Set.copyOf(permissions);
    }

    public Set<Permission> permissions() {
        return permissions;
    }

    public boolean grants(Permission permission) {
        return permissions.contains(permission);
    }
}
