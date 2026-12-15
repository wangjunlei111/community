package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.service.PostImageService;
import com._596.community.service.QuestionService.PostFields;
import com._596.community.service.QuestionService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class PublishController {
    private static final String IMAGE_ERROR = "请选择可正常打开的 JPG 或 PNG 图片，大小最多 5 MB，宽高最多 4096 像素。";
    private final QuestionService questions;
    private final PostImageService images;

    @RequireLogin
    @GetMapping("/publish")
    public String publish(HttpSession session, Model model) {
        FormToken.PUBLISH.getOrCreate(session);
        // A new form gets a new submission ID. The session token serves as CSRF protection.
        model.addAttribute("submissionId", UUID.randomUUID());
        return "publish";
    }

    @RequireLogin
    @PostMapping("/publish")
    public String submit(@RequestParam(defaultValue = "") String title,
                         @RequestParam(defaultValue = "") String description,
                         @RequestParam(defaultValue = "") String tag,
                         @RequestParam(defaultValue = "") String token,
                         @RequestParam(required = false) UUID submissionId,
                         @RequestParam(required = false) MultipartFile image,
                         @SessionAttribute("user") GithubUser user,
                         HttpSession session, Model model, RedirectAttributes redirect) {
        if (submissionId == null || !FormToken.PUBLISH.matches(session, token)) {
            return "redirect:/publish";
        }

        // Keep the same submission ID when returning the form after validation fails.
        model.addAttribute("submissionId", submissionId);
        var fields = PostFields.from(title, description, tag);
        if (!prepareForm(model, fields)) {
            return "publish";
        }

        PostImage postImage;
        try {
            postImage = images.readImage(image);
        } catch (IOException | IllegalArgumentException ex) {
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        try {
            if (!questions.publish(fields, user.getId(), submissionId, postImage)) {
                model.addAttribute("error", "找不到你的社区账号，请重新登录后再发布。");
                return "publish";
            }
        } catch (DuplicateKeyException ex) {
            // The database constraint also handles two copies of the same POST arriving concurrently.
            redirect.addFlashAttribute("message", "这次提交已发布，无需重复提交。");
            return "redirect:/publish";
        }
        redirect.addFlashAttribute("message", "帖子已发布。");
        return "redirect:/publish";
    }

    @RequireLogin
    @GetMapping("/posts/{id}/edit")
    public String edit(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                       HttpSession session, Model model) {
        var post = questions.requireOwnedPost(id, user.getId());
        FormToken.PUBLISH.getOrCreate(session);
        editContext(model, post, false);
        fillForm(model, new PostFields(post.title(), post.description(), post.tag()));
        return "publish";
    }

    @RequireLogin
    @PostMapping("/posts/{id}/edit")
    public String saveEdit(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                           @RequestParam(defaultValue = "") String title,
                           @RequestParam(defaultValue = "") String description,
                           @RequestParam(defaultValue = "") String tag,
                           @RequestParam(defaultValue = "") String token,
                           @RequestParam(defaultValue = "false") boolean removeImage,
                           @RequestParam(required = false) MultipartFile image,
                           HttpSession session, Model model) {
        var post = questions.requireOwnedPost(id, user.getId());
        if (!FormToken.PUBLISH.matches(session, token)) {
            throw new PageException(ErrorCode.EDIT_TOKEN_EXPIRED);
        }

        editContext(model, post, removeImage);
        var fields = PostFields.from(title, description, tag);
        if (!prepareForm(model, fields)) {
            return "publish";
        }
        if (removeImage && image != null && !image.isEmpty()) {
            model.addAttribute("error", "请选择替换配图或删除配图。");
            return "publish";
        }

        PostImage replacement;
        try {
            replacement = images.readImage(image);
        } catch (IOException | IllegalArgumentException ex) {
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        questions.update(id, user.getId(), fields, removeImage, replacement);
        return "redirect:/posts/" + id;
    }

    private static void editContext(Model model, QuestionFeedItem post, boolean removeImage) {
        model.addAttribute("editingPost", post);
        model.addAttribute("removeImage", removeImage);
    }

    private static boolean prepareForm(Model model, PostFields fields) {
        fillForm(model, fields);
        if (fields.title().isEmpty() || fields.title().length() > 100 || fields.description().isEmpty()
                || fields.description().length() > 10000 || fields.tag().length() > 100) {
            model.addAttribute("error", "请输入帖子标题和内容，标题及标签最多 100 字，内容最多 10000 字。");
            return false;
        }
        return true;
    }

    private static void fillForm(Model model, PostFields fields) {
        model.addAttribute("title", fields.title());
        model.addAttribute("description", fields.description());
        model.addAttribute("tag", fields.tag());
    }

    @GetMapping("/posts/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable long id) {
        PostImage image = images.find(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .body(image.content());
    }
}
