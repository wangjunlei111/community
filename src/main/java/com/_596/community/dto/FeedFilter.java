package com._596.community.dto;

import java.util.List;

public record FeedFilter(List<String> tags, String keyword, Long board, String sort,
                         String account, String saved, long since) {
    public static FeedFilter personal(String account, String saved) {
        return new FeedFilter(List.of(), "", null, "new", account, saved, 0);
    }
}
