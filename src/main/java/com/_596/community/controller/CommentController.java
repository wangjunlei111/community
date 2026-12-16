package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.ResultDTO;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.interceptor.CommunityAction;
import com._596.community.service.AccessService.Viewer;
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

    @CommunityAction
    @PostMapping("/posts/{id}/comments/{commentId}/edit")
    public String edit(@PathVariable long id, @PathVariable long commentId, @RequestAttribute Viewer viewer,
                       @RequestParam String body) {
        commentService.edit(id, commentId, viewer.id(), body);
        return "redirect:/posts/" + id + "/comments/" + commentId;
    }

    @GetMapping("/posts/{id}/comments/{commentId}")
    public String locateComment(@PathVariable long id, @PathVariable long commentId,
                                RedirectAttributes redirect) {
        commentService.requireTarget(id, commentId);
        // 目标可能位于串内第二页，交给详情页按当前数据同时计算两层页码。
        redirect.addAttribute("focus", commentId);
        return "redirect:/posts/" + id + "#comment-" + commentId;
    }

    @GetMapping("/posts/{id}/comments/{rootId}/replies")
    public String replies(@PathVariable long id, @PathVariable long rootId,
                          @RequestParam(defaultValue = "1") long page,
                          @SessionAttribute(name = "user", required = false) GithubUser user, Model model) {
        model.addAttribute("postId", id);
        model.addAttribute("replies", commentService.replies(id, rootId, page, viewer(user)));
        return "post-comment :: replies";
    }

    @GetMapping("/posts/{id}/comments/list")
    public String commentList(@PathVariable long id, @RequestParam long focus,
                              @SessionAttribute(name = "user", required = false) GithubUser user, Model model) {
        return renderList(id, 1, focus, user, model);
    }

    private String viewer(GithubUser user) {
        return user == null ? null : user.getId().toString();
    }

    private String renderList(long id, long page, Long focus, GithubUser user, Model model) {
        model.addAttribute("postId", id);
        model.addAttribute("focus", focus);
        model.addAttribute("commentCount", questionMapper.findCommentCount(id));
        model.addAttribute("discussion", commentService.listForPost(id, page, focus, viewer(user)));
        return "post :: commentList";
    }

    @RequireLogin
    @ResponseBody
    @PostMapping("/posts/{id}/comments/{commentId}/like")
    public ResultDTO<Long> like(@PathVariable long id, @PathVariable long commentId,
                                @SessionAttribute("user") GithubUser user, @RequestParam boolean liked,
                                @RequestParam(defaultValue = "") String token, HttpSession session) {
        checkToken(session, token);
        return ResultDTO.ok(commentService.setLike(id, commentId, user.getId(), liked));
    }

    @RequireLogin
    @PostMapping("/posts/{id}/comments/{commentId}/delete")
    public String delete(@PathVariable long id, @PathVariable long commentId,
                         @SessionAttribute("user") GithubUser user,
                         @RequestParam(defaultValue = "1") long commentPage,
                         @RequestParam(defaultValue = "") String token, HttpSession session, Model model) {
        checkToken(session, token);
        commentService.delete(id, commentId, user.getId());
        return renderList(id, commentPage, null, user, model);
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
        model.addAttribute("submissionId", UUID.randomUUID());
        return renderList(id, 1, focus, user, model);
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
        long added = commentService.add(id, user.getId(), content, replyTo, submissionId);
        return "redirect:/posts/" + id + "/comments/" + added;
    }
}
