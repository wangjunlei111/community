package com._596.community;

import com._596.community.exception.PageException;
import com._596.community.service.PostCommentService;
import com._596.community.service.PostImageService;
import com._596.community.service.PostViewService;
import com._596.community.service.QuestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:feed_test")
@Transactional
class CommunityApplicationTests {

    @Autowired JdbcTemplate db;
    @Autowired QuestionService questions;
    @Autowired PostCommentService comments;
    @Autowired PostViewService views;
    @Autowired PostImageService images;

    @Test
    void publishAndEditPreserveOwnershipAndImage() throws IOException {
        db.update("INSERT INTO \"user\" (ID, ACCOUNT_ID) VALUES (1,'101'), (2,'202')");
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var image = images.readImage(new MockMultipartFile("image", png));
        assertThrows(IOException.class, () -> images.readImage(new MockMultipartFile("image", new byte[]{1})));
        var fields = QuestionService.PostFields.from(" title ", " body ", " PC ");
        assertTrue(questions.publish(fields, 101, UUID.randomUUID(), image));
        long id = questions.listOwnPosts(101, 1).questions().getFirst().id();
        assertEquals("title", questions.requireOwnedPost(id, 101).title());
        assertThrows(PageException.class, () -> questions.requireOwnedPost(id, 202));
        assertThrows(PageException.class, () -> questions.update(id, 202, fields, true, null));
        questions.update(id, 101, fields, false, null);
        assertArrayEquals(png, images.find(id).content());
        questions.update(id, 101, fields, true, null);
        assertThrows(PageException.class, () -> images.find(id));
    }

    @Autowired com._596.community.service.GalleryService gallery;

    @Test
    void migrateLegacyPictures() {
        seedPosts();
        db.update("UPDATE QUESTION SET IMAGE_TYPE='image/png',IMAGE_CONTENT=? WHERE ID=1", new byte[]{1,2});
        db.update("INSERT INTO POST_IMAGE(POST_ID,SLOT,MIME,CONTENT) VALUES(1,2,'image/png',?)", new byte[]{3,4});
        assertArrayEquals(new byte[]{1,2},images.find(1).content());
        assertEquals(java.util.List.of(1L),gallery.pending(0));
        gallery.migrate(1);
        gallery.migrate(1);
        assertTrue(gallery.pending(0).isEmpty());
        assertArrayEquals(new byte[]{1,2},images.find(1).content());
        assertArrayEquals(new byte[]{3,4},images.find(1,2).content());
        assertEquals(0,db.queryForObject("SELECT COUNT(IMAGE_CONTENT) FROM QUESTION",Integer.class));
    }

    private void seedPosts() {
        db.update("INSERT INTO \"user\" (ID, ACCOUNT_ID) VALUES (1,'101'), (2,'202')");
        for (int i = 1; i <= 12; i++) {
            db.update("INSERT INTO QUESTION (ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE,TAG) VALUES (?,?,?,?,?,?)",
                    i, "title", "body", i == 12 ? 2 : 1, i, i % 2 == 0 ? "PC" : "PS");
        }
    }

    @Test
    void filtersAndPaginationUseTheSameScope() {
        seedPosts();
        var last = questions.listPosts("", 999);
        assertEquals(12, last.totalPosts());
        assertEquals(2, last.currentPage());
        assertEquals(2, last.questions().size());
        assertEquals(2, last.questions().getFirst().id());

        var tagged = questions.listPosts(" PC ", 0);
        assertEquals(6, tagged.totalPosts());
        assertEquals(6, tagged.questions().size());
        assertTrue(tagged.questions().stream().allMatch(post -> "PC".equals(post.tag())));
        var own = questions.listOwnPosts(101, 1);
        assertEquals(11, own.totalPosts());
        assertEquals(10, own.questions().size());
        assertTrue(own.questions().stream().allMatch(post -> post.isOwnedBy(101L)));
        assertTrue(questions.listPosts("missing", 1).questions().isEmpty());
        assertTrue(comments.listReceived(101, 1).comments().isEmpty());
    }

    @Test
    void countsOneViewPerSessionWithinWindow() {
        seedPosts();
        var session = new MockHttpSession();
        assertEquals(1, views.recordView(1, session));
        assertEquals(1, views.recordView(1, session));
        assertEquals(2, views.recordView(1, new MockHttpSession()));
        assertEquals(2L, db.queryForObject("SELECT VIEW_COUNT FROM QUESTION WHERE ID=1", Long.class));
    }

}
