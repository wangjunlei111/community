package com._596.community.dto;

import java.util.List;

public record FeedFilter(List<String> tags, String keyword, Long board, String sort,
                         String account, String saved, long since) {
    public List<String> getTerms() {
        return terms(keyword);
    }

    public static List<String> terms(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        return java.util.Arrays.stream(keyword.strip().toLowerCase(java.util.Locale.ROOT).split("(?U)\\s+"))
                .distinct().toList();
    }

    public static FeedFilter personal(String account, String saved) {
        return new FeedFilter(List.of(), "", null, "new", account, saved, 0);
    }
}
