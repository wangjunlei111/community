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
        properties = {"spring.datasource.url=jdbc:h2:mem:feature_test", "community.admin-ids=711"})
class FeatureTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate db;
    @Autowired PostCommentService comments;
    @MockitoBean GithubProvider github;
    final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @Autowired com._596.community.service.QuestionService posts;

    @BeforeEach
    void seed() {
        db.update("DELETE FROM COMMENT_LIKE");
        db.update("DELETE FROM NOTIFICATION");
        db.update("DELETE FROM POST_COMMENT");
        db.update("DELETE FROM QUESTION");
        db.update("DELETE FROM \"user\"");
        db.update("INSERT INTO \"user\" (ID,ACCOUNT_ID,NAME) VALUES (71,'711','host'),(72,'722','guest'),(73,'733','third')");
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

    @Test
    void moderationAndBanRequireServerSideAuthority() throws Exception {
        long comment = comments.add(42, 733, "spam", null, UUID.randomUUID());
        String csrf = login(722);
        assertTrue(get("/posts/42").contains("提交举报"));
        assertEquals(403, http("/admin", null).statusCode());
        assertEquals(403, http("/admin/posts/42/pin", csrf + "&active=true").statusCode());
        assertEquals(403, http("/admin/users/73/ban", csrf + "&banned=true").statusCode());
        submit("/posts/42/report", csrf + "&reason=bad&comment=" + comment);
        submit("/posts/42/report", csrf + "&reason=bad&comment=" + comment);
        submit("/posts/42/report", csrf + "&reason=title");
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM CONTENT_REPORT", Integer.class));
        var cookies = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore();
        String guestCookie = cookies.getCookies().getFirst().toString();
        cookies.removeAll();
        csrf = login(711);
        submit("/admin/posts/42/pin", csrf + "&active=true");
        submit("/admin/posts/42/feature", csrf + "&active=true");
        assertTrue(get("/?sort=featured").contains("置顶"));
        assertTrue(get("/posts/42").contains("取消加精"));
        assertTrue(get("/admin").contains("spam"));
        assertTrue(get("/admin?tab=users&q=722").contains("player722"));
        long report = db.queryForObject("SELECT ID FROM CONTENT_REPORT WHERE COMMENT_ID IS NOT NULL", Long.class);
        submit("/admin/reports/" + report, csrf + "&decision=remove");
        assertEquals(404, http("/posts/42/comments/" + comment, null).statusCode());
        assertEquals(404, http("/admin/reports/" + report, csrf + "&decision=remove").statusCode());
        assertEquals(403, http("/admin/users/71/ban", csrf + "&banned=true").statusCode());
        submit("/admin/users/72/ban", csrf + "&banned=true");
        var bannedRequest = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/profile"))
                .header("Cookie", guestCookie).build();
        assertEquals(403, HttpClient.newHttpClient().send(bannedRequest, HttpResponse.BodyHandlers.ofString()).statusCode());
        submit("/admin/users/72/ban", csrf + "&banned=false");
        long last = db.queryForObject("SELECT ID FROM CONTENT_REPORT WHERE DECISION IS NULL", Long.class);
        submit("/admin/reports/" + last, csrf + "&decision=dismiss");
        assertTrue(get("/admin").contains("暂无记录"));
        login(722);
    }

    @Test
    void oneRemainingSeatCannotBeAllocatedTwice() throws Exception {
        db.update("""
                INSERT INTO TEAM(POST_ID,GAME,MEMBERS,CAPACITY,STARTS_AT,RANK_REQUIREMENT)
                VALUES(42,'CS2',4,5,TIMESTAMP '2099-01-01 10:00:00','any')
                """);
        db.update("INSERT INTO TEAM_APPLICATION(POST_ID,USER_ID) VALUES(42,72),(42,73)");
        String csrf = login(711);
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var results = java.util.stream.IntStream.of(72,73).mapToObj(id -> pool.submit(() -> {
                barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return http("/posts/42/team/decide", csrf + "&applicant=" + id + "&accept=true").statusCode();
            })).toList();
            assertEquals(java.util.Set.of(302,409), java.util.Set.of(results.getFirst().get(),results.getLast().get()));
        }
        assertEquals(5, db.queryForObject("SELECT MEMBERS FROM TEAM WHERE POST_ID=42", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM TEAM_APPLICATION WHERE STATUS='accepted'", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM NOTIFICATION WHERE KIND='accepted'", Integer.class));
    }

    @Test
    void sortingPaginationAndFollowDoNotDuplicateReplies() throws Exception {
        String csrf = login(711);
        submit("/posts/42/actions/follow", csrf + "&active=true");
        comments.add(42,722,"one reply",null,UUID.randomUUID());
        assertEquals("1", get("/notifications/unread"));
        submit("/posts/42/actions/follow", csrf + "&active=false");
        assertTrue(get("/posts/42").contains("0 关注"));
        for (int i=0; i<11; i++) {
            db.update("INSERT INTO QUESTION(ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE,TAG,VIEW_COUNT) VALUES(?,?,?,?,?,?,?)",
                    80+i, "Team " + i, "50% players", 72, System.currentTimeMillis()-i*1000, "PC", i);
        }
        var page = get("/?q=50%25&tag=PC&sort=hot");
        assertTrue(page.contains("q=50%25&amp;sort=hot&amp;tag=PC&amp;page=2"));
        assertTrue(page.indexOf("Team 10") < page.indexOf("Team 9"));
        assertTrue(get("/?q=50%25&tag=PC&sort=hot&page=2").contains("Team 0"));
        submit("/admin/posts/80/pin",csrf + "&active=true");
        assertTrue(get("/?sort=hot").indexOf("Team 0") < get("/?sort=hot").indexOf("Team 10"));
    }

    @Test
    void searchAndInlineImageLifecycle() throws Exception {
        login(711);
        String form = get("/publish");
        assertTrue(form.contains("site-footer"));
        String boundary = "testUpload";
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        var upload = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/publish/images"))
                .header("Content-Type","multipart/form-data; boundary=" + boundary)
                .header("Accept","application/json")
                .POST(HttpRequest.BodyPublishers.concat(
                    HttpRequest.BodyPublishers.ofString("--testUpload\r\nContent-Disposition: form-data; name=\"token\"\r\n\r\n"
                        + field("token",form) + "\r\n--testUpload\r\nContent-Disposition: form-data; name=\"file\"; filename=\"img.png\"\r\nContent-Type: image/png\r\n\r\n"),
                    HttpRequest.BodyPublishers.ofByteArray(png),
                    HttpRequest.BodyPublishers.ofString("\r\n--testUpload--\r\n"))).build();
        var response = client.send(upload, HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),response.body());
        assertTrue(response.headers().firstValue("X-Trace-Id").isPresent());
        String url = extract("(/media/[a-f0-9-]+)",response.body());
        assertEquals(200,http(url,null).statusCode());
        var guest = HttpClient.newHttpClient();
        var read = HttpRequest.newBuilder(URI.create("http://localhost:" + port + url)).build();
        assertEquals(404,guest.send(read,HttpResponse.BodyHandlers.discarding()).statusCode());
        var fields = com._596.community.service.QuestionService.PostFields.from("game","alpha ![demo](" + url +
                ") ![remote](https://evil.invalid/x)", "PC",true);
        assertThrows(com._596.community.exception.PageException.class, () -> posts.publish(fields,722,UUID.randomUUID(),null));
        assertTrue(posts.publish(fields,711,UUID.randomUUID(),null));
        db.update("UPDATE QUESTION SET GMT_CREATE=9999999999999 WHERE ID=42");
        var result = posts.search("", "GAME alpha game", null, "new",1);
        assertEquals(2,result.totalPosts());
        long id = result.questions().getFirst().id();
        assertNotEquals(42L,id);
        var html = get("/posts/" + id);
        assertTrue(html.contains("src=\"" + url + "\""),html);
        assertFalse(html.contains("evil.invalid"));
        assertArrayEquals(png,guest.send(read,HttpResponse.BodyHandlers.ofByteArray()).body());
        posts.update(id,711,new com._596.community.service.QuestionService.PostFields("title","text","PC"),false,null);
        assertEquals(404,guest.send(read,HttpResponse.BodyHandlers.discarding()).statusCode());
    }

    private String login(long account) throws Exception {
        String auth = http("/login/github", null).headers().firstValue("Location").orElseThrow();
        var user = new GithubUser();
        user.setId(account);
        user.setLogin("player" + account);
        when(github.getAccessToken(any())).thenReturn("mock");
        when(github.getUser("mock")).thenReturn(user);
        postLogin(auth);
        return "actionToken=" + extract("name=\"actionToken\" value=\"([^\"]+)", get("/"));
    }

    private void postLogin(String auth) throws Exception {
        assertEquals(302, http("/callback?code=test&state=" + extract("state=([^&]+)", auth), null).statusCode());
    }

    private void submit(String path, String form) throws Exception {
        var result = http(path, form);
        assertEquals(302, result.statusCode(), path + " " + result.body());
    }

    private String field(String name, String html) {
        return extract("name=\"" + name + "\" value=\"([^\"]+)", html);
    }

    @Test
    void profileSearchActivitiesAndDeletion() throws Exception {
        String csrf = login(722);
        assertEquals(403, http("/logout", "actionToken=no").statusCode());
        submit("/profile/details", csrf + "&name=NewName&bio=Hello");
        assertTrue(get("/profile/details").contains("Hello"));
        submit("/logout", csrf);
        assertEquals(302, http("/profile", null).statusCode());
        csrf = login(722);
        assertTrue(get("/profile/details").contains("NewName"));
        assertTrue(get("/?q=TeST&sort=hot").contains("/posts/42"));
        assertFalse(get("/?q=%25").contains("/posts/42"));
        assertEquals(400, http("/?sort=unknown", null).statusCode());
        assertEquals(403, http("/posts/42/delete", csrf).statusCode());
        for (String kind : java.util.List.of("like","favorite","follow")) {
            submit("/posts/42/actions/" + kind, csrf + "&active=true");
            submit("/posts/42/actions/" + kind, csrf + "&active=true");
        }
        var page = get("/posts/42");
        assertTrue(page.contains("取消点赞") && page.contains("取消收藏") && page.contains("1 关注"));
        assertTrue(get("/profile/favorites").contains("/posts/42"));
        assertTrue(get("/profile/following").contains("/posts/42"));
        long comment = comments.add(42, 733, "other", null, UUID.randomUUID());
        assertEquals("1", get("/notifications/unread"));
        assertTrue(get("/notifications?kind=follow").contains("other"));
        assertEquals(403, http("/posts/42/comments/" + comment + "/edit", csrf + "&body=x").statusCode());
        long own = comments.add(42, 722, "original", null, UUID.randomUUID());
        submit("/posts/42/comments/" + own + "/edit", csrf + "&body=modified");
        assertTrue(get("/profile/comments").contains("modified"));
        assertTrue(get("/posts/42").contains("已编辑"));
        submit("/posts/42/actions/favorite", csrf + "&active=false");
        assertFalse(get("/profile/favorites").contains("/posts/42"));
        csrf = login(711);
        assertTrue(get("/notifications?kind=like").contains("赞了你的帖子"));
        submit("/posts/42/delete", csrf);
        assertEquals("0", get("/notifications/unread"));
        assertEquals(404, http("/posts/42", null).statusCode());
        assertEquals(404, http("/posts/42/comments/" + own, null).statusCode());
        assertEquals(404, http("/posts/42/actions/like", csrf + "&active=true").statusCode());
        assertFalse(get("/profile/replies").contains("modified"));
    }

    @Test
    void draftsBoardsAndTeamWorkflow() throws Exception {
        String csrf = login(711);
        long board = db.queryForObject("SELECT ID FROM TAG WHERE NAME='CS2'", Long.class);
        submit("/boards/" + board + "/follow", csrf + "&active=true");
        assertTrue(get("/?board=" + board).contains("取消关注分区"));
        assertTrue(get("/profile/following").contains("CS2"));
        String form = get("/publish?tag=CS2");
        assertTrue(form.contains("formaction=\"/drafts\""));
        String id = field("submissionId", form);
        String data = "token=" + field("token",form) + "&submissionId=" + id + "&title=Party&description=join&tag=CS2";
        submit("/drafts", data);
        assertTrue(get("/profile/drafts").contains("Party"));
        login(722);
        assertEquals(404, http("/publish?draft=" + id, null).statusCode());
        csrf = login(711);
        String restored = get("/publish?draft=" + id);
        assertTrue(restored.contains("Party"));
        data = "token=" + field("token", restored) + data.substring(data.indexOf("&submissionId"));
        assertTrue(http("/publish", data + "&recruit=true&members=1&capacity=2").body().contains("组队人数"));
        submit("/publish", data + "&recruit=true&game=CS2&members=1&capacity=2&startsAt=2099-10-10T18%3A30");
        assertFalse(get("/profile/drafts").contains("Party"));
        assertTrue(get("/?board=" + board + "&tag=CS2&q=join").contains("Party"));
        long post = posts.listPosts("CS2", 1).questions().getFirst().id();
        String path = "/posts/" + post;
        assertTrue(get(path).contains("招募中"));
        assertEquals(403, http(path + "/team/apply", csrf).statusCode());
        csrf = login(722);
        submit(path + "/team/apply", csrf);
        submit(path + "/team/apply", csrf);
        assertTrue(get(path).contains("待审核"));
        assertEquals(403, http(path + "/team/decide", csrf + "&applicant=72&accept=true").statusCode());
        csrf = login(711);
        assertEquals("1", get("/notifications/unread"));
        assertTrue(get("/notifications?kind=team").contains("申请加入你的队伍"));
        assertTrue(get(path).contains("同意"));
        submit(path + "/team/decide", csrf + "&applicant=72&accept=true");
        assertTrue(get(path).contains("已满员"));
        csrf = login(733);
        assertEquals(409, http(path + "/team/apply", csrf).statusCode());
        login(722);
        assertTrue(get("/notifications?kind=team").contains("通过了你的组队申请"));
    }

    @Test
    void galleryAndTagSearch() throws Exception {
        login(711);
        var form = get("/publish");
        var body = new java.io.ByteArrayOutputStream();
        for (var entry : java.util.Map.of("token",field("token",form),"submissionId",field("submissionId",form),
                "title","gallery","description","demo","tag","PC").entrySet()) {
            body.write(("--part\r\nContent-Disposition: form-data; name=\"" + entry.getKey()
                    + "\"\r\n\r\n" + entry.getValue() + "\r\n").getBytes());
        }
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        for (int n=0; n<2; n++) {
            body.write(("--part\r\nContent-Disposition: form-data; name=\"image\"; filename=\"img.png\"\r\n"
                    + "Content-Type: image/png\r\n\r\n").getBytes());
            body.write(png);
            body.write("\r\n".getBytes());
        }
        body.write("--part--\r\n".getBytes());
        var result = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/publish"))
                .header("Content-Type","multipart/form-data; boundary=part")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(302,result.statusCode(), result.body());
        long id = posts.listPosts("PC", 1).questions().getFirst().id();
        assertTrue(get("/?tag=PC&q=demo").contains("slot=2"));
        assertTrue(get("/posts/" + id).contains("slot=2"));
        assertEquals(200, http("/posts/" + id + "/image?slot=2", null).statusCode());
        assertEquals(404, http("/posts/" + id + "/image?slot=3", null).statusCode());
        submit("/posts/" + id + "/delete", "actionToken=" + field("actionToken", form));
        assertEquals(404, http("/posts/" + id + "/image?slot=2", null).statusCode());
        assertEquals(404, http("/posts/" + id + "/image", null).statusCode());
    }
}
