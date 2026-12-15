package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.ResultDTO;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.mapper.QuestionMapper;
import com._596.community.service.PostCommentService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class CommentController {
    private final QuestionMapper questionMapper;
    private final PostCommentService commentService;

    @GetMapping("/posts/{id}/comments/{commentId}")
    public String locateComment(@PathVariable long id, @PathVariable long commentId,
                                RedirectAttributes redirect) {
        // 每次点击定位链接时重新计算页码，避免新评论改变旧讨论串所在页。
        redirect.addAttribute("commentPage", commentService.requirePage(id, commentId));
        return "redirect:/posts/" + id + "#comment-" + commentId;
    }

    // 根据实际写入的 ID 定位讨论串，复用首屏的模板和分页逻辑。
    @GetMapping("/posts/{id}/comments/list")
    public String commentList(@PathVariable long id, @RequestParam long focus, Model model) {
        return renderList(id, focus, model);
    }

    private String renderList(long id, long focus, Model model) {
        long page = commentService.requirePage(id, focus);
        model.addAttribute("postId", id);
        model.addAttribute("commentCount", questionMapper.findCommentCount(id));
        model.addAttribute("discussion", commentService.listForPost(id, page));
        return "post :: commentList";
    }

    // 页面提交直接返回渲染好的评论区，保留原来的 JSON 接口供其他客户端使用。
    @RequireLogin
    @PostMapping(value = "/posts/{id}/comments", params = "ajax=fragment")
    public String submitFragment(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                                 @RequestParam(defaultValue = "") String body,
                                 @RequestParam(defaultValue = "") String token,
                                 @RequestParam(required = false) Long replyTo,
                                 @RequestParam UUID submissionId, HttpSession session, Model model) {
        long focus = submit(id, user, body, token, replyTo, submissionId, session);
        model.addAttribute("focus", focus);
        model.addAttribute("submissionId", UUID.randomUUID());
        return renderList(id, focus, model);
    }

    @RequireLogin
    @ResponseBody
    @PostMapping(value = "/posts/{id}/comments", params = "ajax=true")
    public ResultDTO<String> sendComment(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                                         @RequestParam(defaultValue = "") String body,
                                         @RequestParam(defaultValue = "") String token,
                                         @RequestParam(required = false) Long replyTo,
                                         @RequestParam(required = false) UUID submissionId, HttpSession session) {
        return ResultDTO.ok(Long.toString(submit(id, user, body, token, replyTo, submissionId, session)));
    }

    private long submit(long id, GithubUser user, String body, String token, Long replyTo,
                        UUID submissionId, HttpSession session) {
        checkToken(session, token);
        String content = body.strip();
        if (invalidContent(content)) {
            throw new PageException(ErrorCode.COMMENT_INVALID);
        }
        return commentService.add(id, user.getId(), content, replyTo, submissionId);
    }

    private void checkToken(HttpSession session, String token) {
        if (!FormToken.COMMENT.matches(session, token)) {
            throw new PageException(ErrorCode.COMMENT_TOKEN_EXPIRED);
        }
    }

    private boolean invalidContent(String content) {
        return content.isEmpty() || content.length() > 2000;
    }

    @RequireLogin
    @PostMapping(value = "/posts/{id}/comments", params = "!ajax")
    public String comment(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                          @RequestParam(defaultValue = "") String body, @RequestParam(defaultValue = "") String token,
                          @RequestParam(required = false) Long replyTo,
                          @RequestParam(required = false) UUID submissionId,
                          @RequestParam(defaultValue = "1") long commentPage,
                          HttpSession session, RedirectAttributes redirect) {
        checkToken(session, token);

        String content = body.strip();
        if (invalidContent(content)) {
            redirect.addFlashAttribute("commentError", ErrorCode.COMMENT_INVALID.getMessage());
            redirect.addFlashAttribute("commentDraft", content.length() > 2000 ? "" : body);
            if (replyTo != null) {
                redirect.addAttribute("replyTo", replyTo);
            }
            redirect.addAttribute("commentPage", commentPage);
            return "redirect:/posts/" + id + "#comment-form";
        }
        commentService.add(id, user.getId(), content, replyTo, submissionId);
        return replyTo == null ? "redirect:/posts/" + id + "#comments"
                : "redirect:/posts/" + id + "/comments/" + replyTo;
    }
}
