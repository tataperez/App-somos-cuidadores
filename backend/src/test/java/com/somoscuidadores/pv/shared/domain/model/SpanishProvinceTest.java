package com.somoscuidadores.pv.shared.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpanishProvinceTest {

    @Test
    void basqueProvincesUseTheirOfficialNames() {
        assertThat(SpanishProvince.ofPostalCode("01001")).contains("Araba/Álava");
        assertThat(SpanishProvince.ofPostalCode("20018")).contains("Gipuzkoa");
        assertThat(SpanishProvince.ofPostalCode("48001")).contains("Bizkaia");
        assertThat(SpanishProvince.ofPostalCode("53000")).isEmpty();
        assertThat(SpanishProvince.ofPostalCode("00123")).isEmpty();
        assertThat(SpanishProvince.ofPostalCode("4800")).isEmpty();
    }

    @Test
    void theFullAddressAddsTheProvinceWithoutRepeatingIt() {
        assertThat(SpanishProvince.fullAddress("Gran Vía 1", "48001", "Bilbao")).isEqualTo("Gran Vía 1, 48001 Bilbao, Bizkaia");
        assertThat(SpanishProvince.fullAddress("Calle Dato 10", "01005", "Vitoria-Gasteiz"))
            .isEqualTo("Calle Dato 10, 01005 Vitoria-Gasteiz, Araba/Álava");
        // Municipio pequeño de Gipuzkoa
        assertThat(SpanishProvince.fullAddress("Kale Nagusia 3", "20493", "Hernialde"))
            .isEqualTo("Kale Nagusia 3, 20493 Hernialde, Gipuzkoa");
        // La localidad ya es la provincia, o ya se nombra (con o sin tilde): no se repite
        assertThat(SpanishProvince.fullAddress("Calle Luna 5", "28004", "Madrid")).isEqualTo("Calle Luna 5, 28004 Madrid");
        assertThat(SpanishProvince.fullAddress("Calle Mayor 2, Alava", "01001", "Vitoria"))
            .isEqualTo("Calle Mayor 2, Alava, 01001 Vitoria");
        // Sin código postal: tal cual
        assertThat(SpanishProvince.fullAddress("Caserío Ibarra", null, "Zeanuri")).isEqualTo("Caserío Ibarra, Zeanuri");
    }
}
