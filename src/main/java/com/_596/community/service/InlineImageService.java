package com._596.community.service;

import com._596.community.dto.PostImage;
import com._596.community.exception.*;
import com._596.community.storage.MediaStore;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InlineImageService {
    private final JdbcTemplate db;
    private final MediaStore storage;
    private final MarkdownService markdown;

    @Transactional
    public String upload(int owner, PostImage image) {
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO INLINE_IMAGE(ID,OWNER_ID,MIME,IMAGE_KEY) VALUES(?,?,?,?)",
                id,owner,image.contentType(),storage.save(image));
        return "/media/" + id;
    }

    // 只有图片所有者能把草稿图片绑定到自己发布的帖子。
    public boolean valid(long account, String source) {
        var ids = markdown.images(source);
        if (ids.size()>9) return false;
        for (String id : ids) {
            if (!Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM INLINE_IMAGE i JOIN "user" u ON u.ID=i.OWNER_ID
                                  WHERE i.ID=? AND u.ACCOUNT_ID=?)
                    """,Boolean.class,id,Long.toString(account)))) return false;
        }
        return true;
    }

    public void bind(long post, String source, boolean enabled) {
        db.update("DELETE FROM INLINE_USAGE WHERE POST_ID=?",post);
        if (!enabled) return;
        var ids = markdown.images(source);
        if (ids.size()>9) throw new PageException(ErrorCode.BAD_REQUEST);
        for (String id : ids) {
            int rows = db.update("""
                    INSERT INTO INLINE_USAGE(POST_ID,IMAGE_ID)
                    SELECT q.ID,i.ID FROM QUESTION q JOIN INLINE_IMAGE i ON q.CREATOR=i.OWNER_ID
                    WHERE q.ID=? AND i.ID=? AND NOT q.DELETED
                    """,post,id);
            if (rows!=1) throw new PageException(ErrorCode.IMAGE_NOT_FOUND);
        }
    }

    public ResponseEntity<byte[]> serve(String id, int viewer) {
        var image = db.query("""
                SELECT MIME,IMAGE_KEY FROM INLINE_IMAGE i WHERE i.ID=? AND
                (i.OWNER_ID=? OR EXISTS(SELECT 1 FROM INLINE_USAGE u JOIN QUESTION q ON q.ID=u.POST_ID
                WHERE u.IMAGE_ID=i.ID AND NOT q.DELETED))
                """, (rs,n) -> new String[]{rs.getString(1),rs.getString(2)}, id,viewer);
        if (image.isEmpty()) throw new PageException(ErrorCode.IMAGE_NOT_FOUND);
        return storage.serve(image.getFirst()[1],image.getFirst()[0]);
    }
}
