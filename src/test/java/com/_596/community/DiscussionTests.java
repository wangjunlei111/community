package com._596.community;

import com._596.community.dto.GithubUser;
import com._596.community.provider.GithubProvider;
import com._596.community.service.PostCommentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:discussion_test")
class DiscussionTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate db;
    @Autowired PostCommentService comments;
    @MockitoBean GithubProvider github;
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @BeforeEach
    void seed() {
        db.update("DELETE FROM COMMENT_LIKE");
        db.update("DELETE FROM POST_COMMENT");
        db.update("DELETE FROM QUESTION");
        db.update("DELETE FROM \"user\"");
        db.update("INSERT INTO \"user\" (ID,ACCOUNT_ID,NAME) VALUES (71,'711','host'),(72,'722','guest')");
        db.update("INSERT INTO QUESTION (ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE) VALUES (42,'game','test',71,1)");
    }

    private HttpResponse<String> http(String path, String data) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (data != null) {
            req.header("Content-Type", "application/x-www-form-urlencoded")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Accept", path.endsWith("/like") ? "application/json" : "text/html")
                    .POST(HttpRequest.BodyPublishers.ofString(data));
        }
        return client.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String get(String path) throws Exception {
        var response = http(path, null);
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }

    private String extract(String pattern, String content) {
        var match = Pattern.compile(pattern).matcher(content);
        assertTrue(match.find(), content);
        return match.group(1);
    }

    private long add(String body, Long parent) {
        return comments.add(42, 711, body, parent, UUID.randomUUID());
    }

    @Test
    void rootsAndRepliesPageIndependentlyAndLocateDeepReply() throws Exception {
        long root = add("original", null);
        long last = root;
        for (int i = 1; i <= 12; i++) last = add("nested-" + i, last);
        for (int i = 0; i < 10; i++) add("newer", null);
        assertFalse(get("/posts/42").contains(">original<"));
        var second = get("/posts/42?commentPage=2");
        assertTrue(second.contains("12 条回复"));
        assertTrue(second.contains("楼主"));
        assertFalse(second.contains("nested-"));
        var replies = "/posts/42/comments/" + root + "/replies";
        assertTrue(get(replies).contains(">nested-10<"));
        assertFalse(get(replies).contains(">nested-11<"));
        assertTrue(get(replies + "?page=2").contains(">nested-12<"));
        assertEquals(404, http(replies.replace("/42/", "/41/"), null).statusCode());
        assertEquals(404, http("/posts/42/comments/" + last + "/replies", null).statusCode());
        var link = http("/posts/42/comments/" + last, null).headers().firstValue("Location").orElseThrow();
        assertTrue(link.endsWith("?focus=" + last + "#comment-" + last), link);
        String focused = get("/posts/42?focus=" + last);
        assertTrue(focused.contains("aria-expanded=\"true\""));
        assertTrue(focused.contains(">nested-12<"));
        assertFalse(focused.contains(">nested-10<"));
        assertEquals(root, db.queryForObject("SELECT ROOT_ID FROM POST_COMMENT WHERE ID=?", Long.class, last));
    }

    private String popupLogin() throws Exception {
        String auth = http("/login/github?popup=true", null).headers().firstValue("Location").orElseThrow();
        String state = extract("state=([^&]+)", auth);
        var user = new GithubUser();
        user.setId(711L);
        user.setLogin("host");
        user.setAvatarUrl("https://example.org/host.png");
        when(github.getAccessToken(any())).thenReturn("fake");
        when(github.getUser("fake")).thenReturn(user);
        String callback = "/callback?code=example&state=" + state;
        assertTrue(http(callback, null).headers().firstValue("Location").orElseThrow().endsWith("/login/complete"));
        assertTrue(get("/login/complete").contains("BroadcastChannel"));
        assertFalse(http(callback, null).headers().firstValue("Location").orElseThrow().endsWith("/login/complete"));
        return extract("name=\"token\" value=\"([^\"]+)", get("/posts/42?refreshSession=true"));
    }

    @Test
    void popupLoginLikesAndDeletionRespectOwnershipAndPreserveDescendants() throws Exception {
        long root = add("remove-me", null);
        long child = comments.add(42, 722, "keep-me", root, UUID.randomUUID());
        String path = "/posts/42/comments/" + root;
        assertEquals(401, http(path + "/like", "liked=true").statusCode());
        String token = "token=" + popupLogin();
        assertTrue(get("/posts/42").contains("https://example.org/host.png"));
        assertEquals(403, http(path + "/like", "liked=true").statusCode());
        for (int i = 0; i < 2; i++) {
            assertTrue(http(path + "/like", token + "&liked=true").body().contains("\"data\":1"));
        }
        assertTrue(get("/posts/42").contains("aria-pressed=\"true\""));
        assertTrue(http(path + "/like", token + "&liked=false").body().contains("\"data\":0"));
        assertEquals(403, http("/posts/42/comments/" + child + "/delete", token).statusCode());
        assertEquals(403, http(path + "/delete", "token=bad").statusCode());
        var result = http(path + "/delete", token);
        assertEquals(200, result.statusCode());
        assertFalse(result.body().contains("remove-me"));
        assertTrue(result.body().contains("该评论已由作者删除"));
        assertTrue(get(path + "/replies").contains("keep-me"));
        assertEquals(404, http(path + "/like", token + "&liked=true").statusCode());
        assertEquals(404, http(path + "/delete", token).statusCode());
        assertEquals(1L, db.queryForObject("SELECT COMMENT_COUNT FROM QUESTION WHERE ID=42", Long.class));
        comments.delete(42, child, 722);
        assertTrue(get("/posts/42").contains("还没有评论。"));
    }
}
