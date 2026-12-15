package com._596.community.dto;

import java.util.List;
import java.util.stream.LongStream;

public record PageWindow(long currentPage, long totalPages, long offset, List<Long> numbers) {
    private static final int LINK_COUNT = 5;

    public static PageWindow of(long totalItems, int pageSize, long requestedPage) {
        long totalPages = Math.ceilDiv(totalItems, pageSize);
        long currentPage = Math.max(1, Math.min(requestedPage, totalPages));
        // 页码窗口尽量围绕当前页排列，接近边界时整体移入有效范围。
        long first = Math.max(1, Math.min(currentPage - LINK_COUNT / 2, totalPages - LINK_COUNT + 1));
        long last = Math.min(totalPages, first + LINK_COUNT - 1);
        long offset = (currentPage - 1) * pageSize;
        return new PageWindow(currentPage, totalPages, offset, LongStream.rangeClosed(first, last).boxed().toList());
    }
}
