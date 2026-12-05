package com.url.shortly.admin.dto;

import java.util.List;
import java.util.function.Function;

/** Generic paged envelope for admin lists. */
public record AdminPageResponse<T>(List<T> items, long total, int pages, int size, int page) {

    public static <E, T> AdminPageResponse<T> of(
            List<E> entities, long total, int pages, int page, int size,
            Function<E, T> mapper) {
        return new AdminPageResponse<>(
                entities.stream().map(mapper).toList(), total, pages, size, page);
    }
}
