package com.somoscuidadores.pv.shared.domain.model;

import java.util.List;
import java.util.function.Function;

/** Página de resultados con el formato de la API: {@code {content, page, size, totalElements, totalPages}}. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public static <T> PageResult<T> of(List<T> content, PageQuery q, long total) {
        int pages = total == 0 ? 0 : (int) ((total + q.size() - 1) / q.size());
        return new PageResult<>(List.copyOf(content), q.page(), q.size(), total, pages);
    }

    public <R> PageResult<R> map(Function<T, R> f) {
        return new PageResult<>(content.stream().map(f).toList(), page, size, totalElements, totalPages);
    }

    /** Petición de página saneada (página ≥ 0; tamaño entre 1 y {@link #MAX_SIZE}). */
    public record PageQuery(int page, int size) {

        public PageQuery {
            page = Math.max(page, 0);
            size = size <= 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        }

        public int offset() {
            return page * size;
        }
    }
}
