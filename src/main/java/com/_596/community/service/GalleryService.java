package com._596.community.service;

import com._596.community.dto.PostImage;
import com._596.community.exception.*;
import com._596.community.storage.MediaStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class GalleryService {
    private final JdbcTemplate db;
    private final MediaStore storage;

    public record Picture(int slot, String mime, String key) {}

    private static final String SLOTS = """
            SELECT ID AS POST_ID,1 AS SLOT,IMAGE_TYPE AS MIME,IMAGE_KEY FROM QUESTION WHERE IMAGE_TYPE IS NOT NULL
            UNION ALL SELECT POST_ID,SLOT,MIME,IMAGE_KEY FROM POST_IMAGE
            """;

    public List<Picture> list(long post) {
        return db.query("SELECT i.SLOT,i.MIME,i.IMAGE_KEY FROM (" + SLOTS +
                ") i JOIN QUESTION q ON q.ID=i.POST_ID WHERE NOT q.DELETED AND q.ID=?",
                (rs,n) -> new Picture(rs.getInt(1),rs.getString(2),rs.getString(3)),post);
    }

    public Picture find(long post, int slot) {
        return list(post).stream().filter(i -> i.slot()==slot).findFirst()
                .orElseThrow(() -> new PageException(ErrorCode.IMAGE_NOT_FOUND));
    }

    public void replacing(long post) {
        list(post).stream().map(Picture::key).filter(Objects::nonNull).forEach(storage::replaced);
    }

    public List<Long> pending(long after) {
        return db.queryForList("SELECT DISTINCT i.POST_ID FROM (" + SLOTS + """
                ) i JOIN QUESTION q ON q.ID=i.POST_ID WHERE NOT q.DELETED AND i.POST_ID>?
                AND (i.IMAGE_KEY IS NULL OR i.IMAGE_KEY NOT LIKE ?) ORDER BY i.POST_ID LIMIT 50
                """, Long.class,after,storage.prefix()+"%");
    }

    // 一帖一个事务，先校验回读的字节再清理旧 BLOB。
    @Transactional
    public void migrate(long post) {
        if (db.queryForList("SELECT ID FROM QUESTION WHERE ID=? AND NOT DELETED FOR UPDATE",post).isEmpty()) return;
        for (Picture pic : list(post)) {
            boolean first = pic.slot()==1;
            if (pic.key()!=null && pic.key().startsWith(storage.prefix())) continue;
            byte[] bytes;
            if (pic.key()!=null) bytes=storage.read(pic.key());
            else if (first) bytes=db.queryForObject("SELECT IMAGE_CONTENT FROM QUESTION WHERE ID=?",byte[].class,post);
            else bytes=db.queryForObject("SELECT CONTENT FROM POST_IMAGE WHERE POST_ID=? AND SLOT=?",byte[].class,post,pic.slot());
            String key=storage.save(new PostImage(pic.mime(),bytes));
            if (!Arrays.equals(bytes,storage.read(key))) throw new IllegalStateException("Image verification failed");
            if (first) db.update("UPDATE QUESTION SET IMAGE_KEY=?,IMAGE_CONTENT=NULL WHERE ID=?",key,post);
            else db.update("UPDATE POST_IMAGE SET IMAGE_KEY=?,CONTENT=NULL WHERE POST_ID=? AND SLOT=?",key,post,pic.slot());
            log.info("media.migrate post={} slot={}",post,pic.slot());
        }
    }
}
