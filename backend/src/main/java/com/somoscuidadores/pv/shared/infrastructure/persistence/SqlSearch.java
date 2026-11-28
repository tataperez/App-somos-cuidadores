package com.somoscuidadores.pv.shared.infrastructure.persistence;

import java.text.Normalizer;
import java.util.Locale;

/** Utilidades para búsquedas de texto en SQL (compatibles con la función {@code unaccent_lower} de la V4). */
public final class SqlSearch {

    private SqlSearch() {
    }

    /**
     * Patrón LIKE "contiene" en minúsculas y sin acentos, con %, _ y \ escapados.
     * Devuelve {@code null} si no hay texto (sin filtro).
     */
    public static String likePattern(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String plain = Normalizer.normalize(text.strip(), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ROOT);
        String escaped = plain.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
