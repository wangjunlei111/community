package com._596.community;

import com._596.community.service.QuestionService.PostFields;
import com._596.community.service.QuestionService;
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

    @Autowired QuestionService posts;

    @Test
    void tagsFilterAndRankAndReplace() throws Exception {
        for (String tags : java.util.List.of("CS2,PC,攻略", "cs2，CS2", "PC,攻略")) {
            assertTrue(posts.publish(PostFields.from(
                    "topic-" + tags, "body", tags), 711, UUID.randomUUID(), null));
        }
        var found = posts.listPosts("CS2,PC", 1);
        assertEquals(1, found.totalPosts());
        long id = found.questions().getFirst().id();
        String detail = get("/posts/" + id);
        assertTrue(detail.indexOf("topic-cs2") > 0);
        assertTrue(detail.indexOf("topic-cs2") < detail.indexOf("topic-PC"));
        assertTrue(get("/?tag=CS2,PC").contains("topic-CS2"));
        posts.update(id, 711, new PostFields("changed", "body", "Xbox"), false, null);
        assertFalse(get("/posts/" + id).contains("相关讨论"));
        assertThrows(IllegalArgumentException.class, () -> posts.publish(
                new PostFields("bad", "body", "PC,CS2,RPG,攻略,Steam,Xbox"),
                711, UUID.randomUUID(), null));
    }

    @Test
    void inboxIsPrivateAndRetrySafe() throws Exception {
        popupLogin();
        long own = add("self", null);
        UUID key = UUID.randomUUID();
        long reply = comments.add(42, 722, "hello", null, key);
        assertEquals(reply, comments.add(42, 722, "hello", null, key));
        add("back", reply);
        comments.setLike(42, own, 722, true);
        comments.setLike(42, own, 722, true);
        assertEquals("2", get("/notifications/unread"));
        String inbox = get("/notifications?kind=reply");
        assertTrue(inbox.contains("hello"));
        assertTrue(inbox.contains("2 条未读消息"));
        assertTrue(get("/profile/questions").contains("2 条未读消息"));
        String messages = get("/profile/replies");
        assertTrue(messages.contains("我的消息"));
        assertTrue(messages.contains("赞了你的评论"));
        assertTrue(messages.contains(">未读</span>"));
        assertFalse(messages.contains(">已读</span>"));
        assertFalse(inbox.contains("赞了你的评论"));
        String token = "token=" + extract("name=\"token\" value=\"([^\"]+)", inbox);
        long other = db.queryForObject("SELECT ID FROM NOTIFICATION WHERE RECEIVER_ID=72", Long.class);
        assertEquals(404, http("/notifications/" + other + "/open", token).statusCode());
        String open = extract("action=\"(/notifications/[0-9]+/open)", inbox);
        assertEquals(403, http(open, "token=bad").statusCode());
        assertTrue(http(open, token).headers().firstValue("Location").orElseThrow().endsWith("/posts/42/comments/" + reply));
        assertEquals("1", get("/notifications/unread"));
        messages = get("/profile/replies");
        assertTrue(messages.contains("1 条未读消息"));
        assertTrue(messages.contains(">已读</span>"));
        assertTrue(messages.contains(">未读</span>"));
        assertEquals(302, http("/notifications/read-all", token).statusCode());
        assertTrue(get("/profile/details").contains("0 条未读消息"));
        assertFalse(get("/notifications").contains(">未读</span>"));
        assertEquals("0", get("/notifications/unread"));
        comments.setLike(42, own, 722, false);
        assertTrue(get("/notifications?kind=like").contains("暂无消息"));
        comments.delete(42, reply, 722);
        assertTrue(get("/notifications").contains("暂无消息"));
    }

    @Test
    void previewAndPublishedMarkdownShareSafeRendering() throws Exception {
        popupLogin();
        String form = get("/publish");
        String token = "token=" + extract("name=\"token\" value=\"([^\"]+)", form);
        String key = extract("name=\"submissionId\" value=\"([^\"]+)", form);
        String source = "## Walkthrough\n\n**bold**\n\n<script>alert(1)</script>\n\n[x](javascript:alert(1))\n\nA|B\n---|---\nx|y";
        String data = token + "&description=" + java.net.URLEncoder.encode(source, java.nio.charset.StandardCharsets.UTF_8);
        var preview = http("/publish/preview", data);
        assertEquals(200, preview.statusCode());
        String html = preview.body();
        assertTrue(html.contains("<strong>bold</strong>") && html.contains("<table>"), html);
        assertFalse(html.contains("<script>") || html.contains("javascript:"), html);
        assertEquals(403, http("/publish/preview", "token=bad&description=x").statusCode());
        assertEquals(302, http("/publish", data + "&title=Guide&tag=RPG&markdown=true&submissionId=" + key).statusCode());
        long id = posts.listPosts("RPG", 1).questions().getFirst().id();
        assertTrue(get("/posts/" + id).contains(html));
        assertFalse(get("/").contains("**bold**"));
        String editPage = get("/posts/" + id + "/edit");
        assertTrue(editPage.contains("**bold**"));
        assertTrue(editPage.contains("category-1"));
        var invalid = http("/posts/" + id + "/edit", data + "&title=Guide&tag=UnknownXYZ");
        assertEquals(200, invalid.statusCode());
        assertTrue(invalid.body().contains("无法识别 UnknownXYZ"));
        assertTrue(invalid.body().contains("**bold**"));
        assertEquals(302, http("/posts/" + id + "/edit", data + "&title=Guide&tag=PC").statusCode());
        assertTrue(get("/posts/" + id).contains("**bold**"));
        assertFalse(get("/posts/42").contains("markdown-body"));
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
