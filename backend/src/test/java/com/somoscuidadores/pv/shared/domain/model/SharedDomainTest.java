package com.somoscuidadores.pv.shared.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SharedDomainTest {

    @ParameterizedTest
    @CsvSource({
        "12345678Z, 12345678Z, DNI",
        "'12.345.678-z', 12345678Z, DNI",
        "x1234567l, X1234567L, NIE",
        "Y1234567X, Y1234567X, NIE",
        "B12345674, B12345674, CIF",
        "Q2826000H, Q2826000H, CIF"
    })
    void acceptsValidTaxIdsAndNormalizes(String raw, String expected, SpanishTaxId.Kind kind) {
        assertThat(SpanishTaxId.normalize(raw)).isEqualTo(expected);
        assertThat(SpanishTaxId.kindOf(expected)).isEqualTo(kind);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678A", "X1234567A", "B12345675", "1234567Z", "ABCDEFGHI", ""})
    void rejectsWrongControlCharacterOrShape(String raw) {
        assertThatThrownBy(() -> SpanishTaxId.normalize(raw))
            .isInstanceOf(InvalidInputException.class)
            .hasMessageContaining("no es válido");
    }

    @ParameterizedTest
    @CsvSource({
        "'1.036.654.321', 1036654321",
        "pa-123456, PA123456",
        "AB1234567, AB1234567",
        "1234567Z, 1234567Z"
    })
    void acceptsOtherIdentityDocuments(String raw, String expected) {
        assertThat(IdentityDocument.normalize(raw)).isEqualTo(expected);
        assertThat(IdentityDocument.normalizePerson(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345678A", "X1234567A", "B12345675", "ABCDEFGHI", "1234", "", "12345678901234567890X"})
    void identityDocumentStillChecksSpanishControlAndShape(String raw) {
        assertThatThrownBy(() -> IdentityDocument.normalize(raw)).isInstanceOf(InvalidInputException.class);
    }

    @Test
    void identityDocumentForPeopleRejectsCompanies() {
        assertThatThrownBy(() -> IdentityDocument.normalizePerson("B12345674")).hasMessageContaining("CIF");
        assertThat(IdentityDocument.normalizePerson("12345678Z")).isEqualTo("12345678Z");
        assertThat(IdentityDocument.normalize("B12345674")).isEqualTo("B12345674");
    }

    @Test
    void personTaxIdRejectsCompanies() {
        assertThatThrownBy(() -> SpanishTaxId.normalizePerson("B12345674")).hasMessageContaining("DNI o NIE");
        assertThat(SpanishTaxId.normalizePerson("12345678Z")).isEqualTo("12345678Z");
    }

    @Test
    void fieldsNormalizeContactData() {
        assertThat(Fields.optionalPhone(" +34 600-11.22.33 ")).isEqualTo("+34600112233");
        assertThat(Fields.optionalEmail(" Ana@Example.COM ")).isEqualTo("ana@example.com");
        assertThat(Fields.optional("   ", "x", 10)).isNull();
        assertThatThrownBy(() -> Fields.optionalPhone("123")).hasMessageContaining("teléfono");
        assertThatThrownBy(() -> Fields.required(" ", "El nombre", 10)).hasMessage("El nombre es obligatorio.");
        assertThatThrownBy(() -> Fields.required("x".repeat(11), "El nombre", 10)).hasMessageContaining("10");
    }

    @Test
    void changesHideSensitiveValues() {
        Map<String, Object> diff = Changes.diff(
            Changes.fields("nombre", "Ana", "notasCuidado", "diabetes", "telefono", null),
            Changes.fields("nombre", "Ana", "notasCuidado", "diabetes tipo 2", "telefono", "600112233"),
            Set.of("notasCuidado"));
        assertThat(diff).containsOnlyKeys("notasCuidado", "telefono");
        assertThat(diff.get("notasCuidado")).isEqualTo("modificado");
        assertThat(diff.toString()).doesNotContain("diabetes");
    }

    @Test
    void pageQueryIsSanitized() {
        assertThat(new PageResult.PageQuery(-3, 0)).isEqualTo(new PageResult.PageQuery(0, PageResult.DEFAULT_SIZE));
        assertThat(new PageResult.PageQuery(2, 5000).size()).isEqualTo(PageResult.MAX_SIZE);
        assertThat(PageResult.of(java.util.List.of(), new PageResult.PageQuery(0, 20), 41).totalPages()).isEqualTo(3);
    }
}
