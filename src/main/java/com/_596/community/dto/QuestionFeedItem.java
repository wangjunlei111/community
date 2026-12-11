package com._596.community.dto;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public record QuestionFeedItem(long id, String title, String description, String tag, long createdAt,
                               long commentCount, long viewCount, long followCount, String authorName,
                               String avatarUrl, boolean hasImage) {
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    public String publishedAt() {
        return DATE_FORMAT.format(Instant.ofEpochMilli(createdAt));
    }
}
