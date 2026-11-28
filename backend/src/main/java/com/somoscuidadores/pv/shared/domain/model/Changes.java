package com.somoscuidadores.pv.shared.domain.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Diferencias antes/después para la auditoría. Los campos sensibles se registran solo como "modificado". */
public final class Changes {

    private Changes() {
    }

    public static Map<String, Object> diff(Map<String, ?> before, Map<String, ?> after, Set<String> sensitive) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : after.entrySet()) {
            Object old = before.get(e.getKey());
            Object now = e.getValue();
            if (!Objects.equals(old, now)) {
                if (sensitive.contains(e.getKey())) {
                    out.put(e.getKey(), "modificado");
                } else {
                    Map<String, Object> pair = new LinkedHashMap<>();
                    pair.put("antes", old == null ? null : old.toString());
                    pair.put("despues", now == null ? null : now.toString());
                    out.put(e.getKey(), pair);
                }
            }
        }
        return out;
    }

    /** Mapa que admite valores nulos (Map.of no los admite). */
    public static Map<String, Object> fields(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }
}
