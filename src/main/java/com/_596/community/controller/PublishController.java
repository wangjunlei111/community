package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.mapper.QuestionMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

@Controller
public class PublishController {
    private static final String PUBLISH_TOKEN = "publishToken";
    private final QuestionMapper questionMapper;

    public PublishController(QuestionMapper questionMapper) {
        this.questionMapper = questionMapper;
    }

    @GetMapping("/publish")
    public String publish(HttpSession session, Model model) {
        if (!(session.getAttribute("user") instanceof GithubUser)) {
            return "redirect:/login/github";
        }
        if (session.getAttribute(PUBLISH_TOKEN) == null) {
            session.setAttribute(PUBLISH_TOKEN, UUID.randomUUID().toString());
        }
        // A new form gets a new submission ID. The session token serves as CSRF protection.
        model.addAttribute("submissionId", UUID.randomUUID());
        return "publish";
    }

    @PostMapping("/publish")
    public String submit(@RequestParam(defaultValue = "") String title,
                         @RequestParam(defaultValue = "") String description,
                         @RequestParam(defaultValue = "") String tag,
                         @RequestParam(defaultValue = "") String token,
                         @RequestParam(required = false) UUID submissionId,
                         HttpSession session, Model model, RedirectAttributes redirect) {
        if (!(session.getAttribute("user") instanceof GithubUser user)) {
            return "redirect:/login/github";
        }
        if (submissionId == null || token.isBlank() || !token.equals(session.getAttribute(PUBLISH_TOKEN))) {
            return "redirect:/publish";
        }

        title = title.strip();
        description = description.strip();
        tag = tag.strip();
        // Keep the same submission ID when returning the form after validation fails.
        model.addAttribute("submissionId", submissionId);
        model.addAttribute("title", title);
        model.addAttribute("description", description);
        model.addAttribute("tag", tag);

        if (title.isEmpty() || title.length() > 100 || description.isEmpty()
                || description.length() > 10000 || tag.length() > 100) {
            model.addAttribute("error", "请输入标题和正文，标题及标签最多 100 字，正文最多 10000 字。");
            return "publish";
        }

        try {
            int inserted = questionMapper.insert(title, description, tag, user.getId().toString(),
                    System.currentTimeMillis(), submissionId.toString());
            if (inserted != 1) {
                model.addAttribute("error", "找不到你的论坛账号，请重新登录后再发布。");
                return "publish";
            }
        } catch (DuplicateKeyException ex) {
            // The database constraint also handles two copies of the same POST arriving concurrently.
            redirect.addFlashAttribute("message", "这次提交已发布，无需重复提交。");
            return "redirect:/publish";
        }
        redirect.addFlashAttribute("message", "问题已发布。");
        return "redirect:/publish";
    }
}
