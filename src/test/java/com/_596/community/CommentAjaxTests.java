package com._596.community;

import com._596.community.dto.GithubUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:comment_test")
class CommentAjaxTests {
    @Autowired JdbcTemplate db;
    @Autowired SessionRepository<?> sessions;
    @Value("${local.server.port}") int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private <S extends Session> String login(SessionRepository<S> repository) {
        S session = repository.createSession();
        GithubUser user = new GithubUser();
        user.setId(596L);
        session.setAttribute("user", user);
        repository.save(session);
        return "SESSION=" + Base64.getEncoder().encodeToString(session.getId().getBytes());
    }

    private HttpResponse<String> request(String path, String cookie, String data) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/posts/1" + path))
                .header("Cookie", cookie);
        if (data != null) {
            builder.header("Accept", path.contains("ajax=fragment") ? "text/html" : "application/json")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(data));
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void submitAndRefreshThread() throws Exception {
        db.update("INSERT INTO \"user\" (ID, ACCOUNT_ID, NAME) VALUES (1,'596','panda596')");
        db.update("INSERT INTO QUESTION (ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE) VALUES (1,'test','post',1,1)");
        String api = "/comments?ajax=true";
        var guest = request(api, "guest=1", "body=test");
        assertEquals(401, guest.statusCode());
        assertTrue(guest.body().contains("\"success\":false"));
        assertTrue(guest.body().contains("\"code\":1001"));
        String cookie = login(sessions);
        var page = request("", cookie, null);
        var token = Pattern.compile("name=\"token\" value=\"([^\"]+)").matcher(page.body());
        assertTrue(token.find());
        String form = "token=" + token.group(1) + "&body=";
        assertEquals(403, request(api, cookie, "body=test").statusCode());
        assertEquals(400, request(api, cookie, form + "+").statusCode());
        assertEquals(404, request(api, cookie, form + "x&replyTo=999").statusCode());
        assertTrue(request(api, cookie, "body=test").body().contains("\"code\":1003"));
        assertTrue(request(api, cookie, form + "+").body().contains("\"code\":3002"));
        assertTrue(request(api, cookie, form + "x&replyTo=999").body().contains("\"code\":3001"));
        assertTrue(request(api, cookie, form + "x&replyTo=bad").body().contains("\"code\":4000"));
        var root = request(api, cookie, form + "hello&replyTo=");
        assertEquals(200, root.statusCode(), root.body());
        assertTrue(root.body().contains("\"code\":0"));
        var id = Pattern.compile("\"data\":\"([0-9]+)\"").matcher(root.body());
        assertTrue(id.find(), root.body());
        var reply = request(api, cookie, form + "%3Cb%3E&replyTo=" + id.group(1));
        assertEquals(200, reply.statusCode(), reply.body());
        assertTrue(id.reset(reply.body()).find());
        String html = request("/comments/list?focus=" + id.group(1), cookie, null).body();
        assertTrue(html.contains("data-count=\"2\""), html);
        assertTrue(html.contains("id=\"comment-" + id.group(1) + "\""));
        assertTrue(html.contains("&lt;b&gt;"));
        assertTrue(html.contains("回复 @panda596"));
        assertFalse(html.contains("<head>"));

        String fragment = "/comments?ajax=fragment";
        var key = Pattern.compile("name=\"submissionId\" value=\"([^\"]+)").matcher(page.body());
        assertTrue(key.find());
        String data = form + "retry&replyTo=" + id.group(1) + "&submissionId=" + key.group(1);
        assertEquals(401, request(fragment, "guest=1", data).statusCode());
        assertTrue(request(fragment, "guest=1", data).body().contains("data-code=\"1001\""));
        var missing = request(fragment, cookie, form + "text&replyTo=999&submissionId=" + key.group(1));
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("data-code=\"3001\""));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var requests = java.util.stream.IntStream.range(0, 4)
                    .mapToObj(i -> pool.submit(() -> request(fragment, cookie, data))).toList();
            for (var pending : requests) {
                var result = pending.get();
                assertEquals(200, result.statusCode(), result.body());
                assertTrue(result.body().contains("data-count=\"3\""), result.body());
                assertTrue(result.body().contains("data-next="));
                assertTrue(result.body().contains("data-focus="));
                assertTrue(result.body().contains("/posts/1?replyTo="));
            }
        }
        var conflict = request(fragment, cookie, data.replace("retry", "other"));
        assertEquals(409, conflict.statusCode());
        assertTrue(conflict.body().contains("data-code=\"3003\""));
        assertEquals(3L, db.queryForObject("SELECT COUNT(*) FROM POST_COMMENT", Long.class));
        var profile = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/profile/questions"))
                .header("Cookie", cookie).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, profile.statusCode());
        assertTrue(profile.body().contains("我的帖子分页"));
    }

    @Test
    void missingPostHasSameBusinessCodeInHtmlAndJson() throws Exception {
        for (String accept : new String[]{"text/html", "application/json"}) {
            var response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/posts/999999"))
                    .header("Accept", accept).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode());
            assertTrue(response.body().contains(accept.equals("text/html") ? "data-code=\"2001\"" : "\"code\":2001"));
        }
    }

    @Test
    void paginationPreservesEncodedTag() throws Exception {
        db.update("INSERT INTO \"user\" (ID, ACCOUNT_ID, NAME) VALUES (80,'880','tester')");
        try {
            for (int i = 80; i <= 90; i++) {
                db.update("INSERT INTO QUESTION (ID,TITLE,DESCRIPTION,CREATOR,GMT_CREATE,TAG) VALUES (?,'t','d',80,1,'A&B')", i);
            }
            var page = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/?tag=A%26B"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, page.statusCode());
            assertTrue(page.body().contains("tag=A%26B&amp;page=2"), page.body());
        } finally {
            db.update("DELETE FROM QUESTION WHERE CREATOR=80");
            db.update("DELETE FROM \"user\" WHERE ID=80");
        }
    }
}
