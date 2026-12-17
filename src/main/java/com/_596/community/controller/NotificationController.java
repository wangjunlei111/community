package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.PageWindow;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.NotificationMapper;
import com._596.community.service.QuestionService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.util.Set;

@Controller
@RequireLogin
@RequiredArgsConstructor
public class NotificationController {
    private static final int SIZE = 10;
    private final NotificationMapper notices;

    private final QuestionService questionService;

    @GetMapping({"/notifications", "/profile/replies"})
    public String inbox(@SessionAttribute("user") GithubUser user, HttpSession session, Model model,
                        @RequestParam(defaultValue = "all") String kind,
                        @RequestParam(defaultValue = "1") long page) {
        if (!Set.of("all", "reply", "like", "follow", "team").contains(kind)) throw new PageException(ErrorCode.BAD_REQUEST);
        String account = user.getId().toString();
        long total = notices.count(account, kind);
        var pages = PageWindow.of(total, SIZE, page);
        model.addAttribute("section", "replies");
        model.addAttribute("postCount", questionService.countOwnPosts(user.getId()));
        model.addAttribute("unreadCount", notices.unread(account));
        model.addAttribute("kind", kind);
        model.addAttribute("total", total);
        model.addAttribute("pages", pages);
        model.addAttribute("items", notices.list(account, kind, pages.offset(), SIZE));
        model.addAttribute("token", FormToken.NOTIFICATION.getOrCreate(session));
        return "notifications";
    }

    @GetMapping("/notifications/unread")
    @ResponseBody
    public long unread(@SessionAttribute("user") GithubUser user) {
        return notices.unread(user.getId().toString());
    }

    @PostMapping("/notifications/{id}/open")
    public String open(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                       @RequestParam String token, HttpSession session) {
        verify(session, token);
        String account = user.getId().toString();
        var item = notices.find(account, id);
        if (item == null || notices.read(account, id) != 1) throw new PageException(ErrorCode.NOT_FOUND);
        if (item.commentId() == null) return "redirect:/posts/" + item.postId()
                + (item.kind().equals("postlike") ? "#actions" : "#team");
        return "redirect:/posts/" + item.postId() + "/comments/" + item.commentId();
    }

    @PostMapping("/notifications/read-all")
    public String readAll(@SessionAttribute("user") GithubUser user, @RequestParam String token, HttpSession session) {
        verify(session, token);
        notices.readAll(user.getId().toString());
        return "redirect:/notifications";
    }

    private static void verify(HttpSession session, String token) {
        if (!FormToken.NOTIFICATION.matches(session, token)) throw new PageException(ErrorCode.FORBIDDEN);
    }
}
