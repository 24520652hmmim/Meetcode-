package com.meetcode.common;

public record PageMetadata(
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious) {

    public static PageMetadata of(int page, int size, long totalElements) {
        if (page < 0 || size < 1 || size > 100 || totalElements < 0) {
            throw new IllegalArgumentException("Invalid pagination bounds");
        }
        long pages = totalElements / size + (totalElements % size == 0 ? 0 : 1);
        if (pages > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Too many pages");
        }
        return new PageMetadata(
                page, size, totalElements, (int) pages, (long) page + 1 < pages, page > 0);
    }
}
