package com.somoscuidadores.pv.shared.domain.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Provincia española a partir de las dos primeras cifras del código postal (01–52). En el País Vasco se usan los
 * nombres oficiales: Araba/Álava (01), Gipuzkoa (20) y Bizkaia (48). Sirve para validar el código postal y para
 * completar las direcciones («…, 48001 Bilbao, Bizkaia»), lo que mejora las rutas en municipios con nombres repetidos.
 */
public final class SpanishProvince {

    private static final Map<String, String> BY_PREFIX = Map.ofEntries(
        Map.entry("01", "Araba/Álava"), Map.entry("02", "Albacete"), Map.entry("03", "Alicante/Alacant"),
        Map.entry("04", "Almería"), Map.entry("05", "Ávila"), Map.entry("06", "Badajoz"),
        Map.entry("07", "Illes Balears"), Map.entry("08", "Barcelona"), Map.entry("09", "Burgos"),
        Map.entry("10", "Cáceres"), Map.entry("11", "Cádiz"), Map.entry("12", "Castellón/Castelló"),
        Map.entry("13", "Ciudad Real"), Map.entry("14", "Córdoba"), Map.entry("15", "A Coruña"),
        Map.entry("16", "Cuenca"), Map.entry("17", "Girona"), Map.entry("18", "Granada"),
        Map.entry("19", "Guadalajara"), Map.entry("20", "Gipuzkoa"), Map.entry("21", "Huelva"),
        Map.entry("22", "Huesca"), Map.entry("23", "Jaén"), Map.entry("24", "León"), Map.entry("25", "Lleida"),
        Map.entry("26", "La Rioja"), Map.entry("27", "Lugo"), Map.entry("28", "Madrid"), Map.entry("29", "Málaga"),
        Map.entry("30", "Murcia"), Map.entry("31", "Navarra"), Map.entry("32", "Ourense"),
        Map.entry("33", "Asturias"), Map.entry("34", "Palencia"), Map.entry("35", "Las Palmas"),
        Map.entry("36", "Pontevedra"), Map.entry("37", "Salamanca"), Map.entry("38", "Santa Cruz de Tenerife"),
        Map.entry("39", "Cantabria"), Map.entry("40", "Segovia"), Map.entry("41", "Sevilla"),
        Map.entry("42", "Soria"), Map.entry("43", "Tarragona"), Map.entry("44", "Teruel"),
        Map.entry("45", "Toledo"), Map.entry("46", "Valencia/València"), Map.entry("47", "Valladolid"),
        Map.entry("48", "Bizkaia"), Map.entry("49", "Zamora"), Map.entry("50", "Zaragoza"),
        Map.entry("51", "Ceuta"), Map.entry("52", "Melilla"));

    private SpanishProvince() {
    }

    /** Provincia de un código postal de 5 cifras, o vacío si no corresponde a ninguna (00, 53–99…). */
    public static Optional<String> ofPostalCode(String postalCode) {
        if (postalCode == null || !postalCode.matches("\\d{5}")) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_PREFIX.get(postalCode.substring(0, 2)));
    }

    /**
     * «Calle, CP Localidad, Provincia»: añade la provincia salvo que la localidad ya la nombre (Madrid, Madrid) o la
     * provincia ya aparezca en la dirección.
     */
    public static String fullAddress(String address, String postalCode, String city) {
        String cityLine = String.join(" ", java.util.stream.Stream.of(postalCode, city)
            .filter(java.util.Objects::nonNull).filter(s -> !s.isBlank()).toList());
        String base = cityLine.isEmpty() ? address : address + ", " + cityLine;
        Optional<String> province = ofPostalCode(postalCode);
        if (province.isEmpty()) {
            return base;
        }
        String normBase = norm(base);
        for (String part : province.get().split("/")) {
            if (normBase.contains(norm(part))) {
                return base;
            }
        }
        return base + ", " + province.get();
    }

    private static String norm(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
