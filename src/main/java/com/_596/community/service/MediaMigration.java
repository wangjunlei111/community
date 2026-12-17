package com._596.community.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name="community.media.migrate",havingValue="true")
public class MediaMigration implements ApplicationRunner {
    private final GalleryService gallery;

    public void run(ApplicationArguments args) {
        long after = 0;
        while (true) {
            var batch = gallery.pending(after);
            if (batch.isEmpty()) return;
            for (long id : batch) gallery.migrate(id);
            after = batch.getLast();
        }
    }
}
