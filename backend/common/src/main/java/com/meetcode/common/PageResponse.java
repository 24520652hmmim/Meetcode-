package com.meetcode.common;

import java.util.List;

public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious) {

    public PageResponse {
        items = List.copyOf(items);
        var expected = PageMetadata.of(page, size, totalElements);
        if (items.size() > size
                || totalPages != expected.totalPages()
                || hasNext != expected.hasNext()
                || hasPrevious != expected.hasPrevious()) {
            throw new IllegalArgumentException("Invalid page metadata");
        }
    }

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long totalElements) {
        var metadata = PageMetadata.of(page, size, totalElements);
        return new PageResponse<>(items, page, size, totalElements, metadata.totalPages(),
                metadata.hasNext(), metadata.hasPrevious());
    }
}
