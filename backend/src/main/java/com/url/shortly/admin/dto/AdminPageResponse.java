package com.url.shortly.admin.dto;

import java.util.List;

/** Generic paged envelope for admin lists. */
public record AdminPageResponse<T>(List<T> items, long total, int pages, int size, int page) {

    public static <T> AdminPageResponse<T> of(
            List<T> items, long total, int pages, int page, int size) {
        return new AdminPageResponse<>(items, total, pages, size, page);
    }
}
