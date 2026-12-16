package com._596.community.dto;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public record PostComment(long id, long postId, String postTitle, String authorName, String body, long createdAt,
                          Long replyToId, String replyToName, Long rootId, boolean deleted,
                          String avatarUrl, boolean owner, boolean mine, long likes, boolean liked,
                          long replies, boolean targetDeleted, Long editedAt, boolean moderated) {
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    public String publishedAt() {
        return DATE_FORMAT.format(Instant.ofEpochMilli(createdAt));
    }
}
