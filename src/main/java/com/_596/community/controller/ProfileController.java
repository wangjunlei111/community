package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.PageWindow;
import com._596.community.mapper.DraftMapper;
import com._596.community.mapper.InteractionMapper;
import com._596.community.service.AccessService.Viewer;
import org.springframework.web.bind.annotation.RequestAttribute;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.service.PostCommentService;
import com._596.community.service.QuestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;

@Controller
@RequireLogin
@RequiredArgsConstructor
public class ProfileController {
    private final QuestionService questionService;
    private final DraftMapper drafts;
    private final InteractionMapper actions;
    private final PostCommentService commentService;

    @GetMapping("/profile")
    public String profile() {
        return "redirect:/profile/questions";
    }

    @GetMapping("/profile/{action}")
    public String profile(@PathVariable String action, @RequestAttribute Viewer viewer,
                          @SessionAttribute("user") GithubUser user,
                          @RequestParam(defaultValue = "1") long page,
                          Model model) {
        // 仅使用当前会话中的 GitHub 账号查询个人数据。
        Long postCount = null;
        Long replyCount = null;
        String title;
        switch (action) {
            case "questions" -> {
                var posts = questionService.listOwnPosts(user.getId(), page);
                model.addAttribute("posts", posts);
                postCount = posts.totalPosts();
                title = "我的帖子";
            }
            case "replies" -> {
                var replies = commentService.listReceived(user.getId(), page);
                model.addAttribute("replies", replies);
                replyCount = replies.total();
                title = "回复我的评论";
            }
            case "favorites", "following" -> {
                boolean favorites = action.equals("favorites");
                if (!favorites) model.addAttribute("followedBoards", actions.boards(viewer.id()).stream()
                        .filter(InteractionMapper.Board::following).toList());
                model.addAttribute("posts", questionService.saved(user.getId(), favorites ? "favorite" : "follow", page));
                title = favorites ? "我的收藏" : "我的关注";
            }
            case "comments" -> {
                model.addAttribute("replies", commentService.mine(user.getId(), page));
                title = "我的评论";
            }
            case "drafts" -> {
                long count = drafts.count(viewer.id());
                var pages = PageWindow.of(count, 10, page);
                model.addAttribute("draftCount", count);
                model.addAttribute("pages", pages);
                model.addAttribute("drafts", drafts.list(viewer.id(), pages.offset()));
                title = "我的草稿";
            }
            case "details" -> title = "个人资料";
            default -> throw new PageException(ErrorCode.PROFILE_NOT_FOUND);
        }

        model.addAttribute("section", action);
        model.addAttribute("postCount", postCount != null ? postCount : questionService.countOwnPosts(user.getId()));
        model.addAttribute("replyCount", replyCount != null ? replyCount : commentService.countReceived(user.getId()));
        model.addAttribute("profileTitle", title);
        return "profile";
    }
}
