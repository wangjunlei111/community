package com._596.community.controller;

import com._596.community.service.TagService;
import com._596.community.service.MarkdownService;
import org.springframework.web.bind.annotation.ResponseBody;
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
import java.util.List;
import com._596.community.mapper.DraftMapper;
import com._596.community.mapper.TeamMapper;
import com._596.community.service.TeamService.Recruitment;
import com._596.community.service.AccessService.Viewer;
import com._596.community.interceptor.CommunityAction;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.ModelAttribute;

@Controller
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class PublishController {
    private static final String IMAGE_ERROR = "最多 9 张 JPG 或 PNG 图片，每张最大 5 MB，宽高最多 4096 像素。";
    private final QuestionService questions;
    private final DraftMapper drafts;
    private final TagService tags;
    private final PostImageService images;
    private final com._596.community.service.InlineImageService inline;
    private final MarkdownService renderer;

    @RequireLogin
    @PostMapping(value = "/publish/preview", produces = "text/html;charset=UTF-8")
    @ResponseBody
    public String preview(@RequestParam String token, @RequestParam String description, HttpSession session) {
        if (!FormToken.PUBLISH.matches(session, token)) throw new PageException(ErrorCode.FORBIDDEN);
        if (description.length() > 10000) throw new PageException(ErrorCode.BAD_REQUEST);
        return renderer.html(description);
    }

    @RequireLogin
    @GetMapping("/publish")
    public String publish(HttpSession session, Model model, @RequestAttribute Viewer viewer,
                          @RequestParam(required = false) UUID draft, @RequestParam(defaultValue = "") String tag) {
        FormToken.PUBLISH.getOrCreate(session);
        model.addAttribute("tagGroups", tags.groups());
        // A new form gets a new submission ID. The session token serves as CSRF protection.
        model.addAttribute("useMarkdown", true);
        model.addAttribute("submissionId", draft == null ? UUID.randomUUID() : draft);
        model.addAttribute("tag", tag);
        if (draft != null) {
            var saved = drafts.find(viewer.id(), draft);
            if (saved == null) throw new PageException(ErrorCode.NOT_FOUND);
            fillForm(model, new PostFields(saved.title(), saved.description(), saved.tag(), saved.markdown()));
        }
        return "publish";
    }

    @RequireLogin
    @PostMapping("/drafts")
    public String saveDraft(@RequestParam UUID submissionId, @RequestParam String token, HttpSession session,
                            @RequestAttribute Viewer viewer, @RequestParam(defaultValue = "") String title,
                            @RequestParam(defaultValue = "") String description, @RequestParam(defaultValue = "") String tag,
                            @RequestParam(defaultValue = "false") boolean markdown) {
        if (!FormToken.PUBLISH.matches(session, token)) throw new PageException(ErrorCode.FORBIDDEN);
        if (title.length() > 100 || description.length() > 10000 || tag.length() > 100)
            throw new PageException(ErrorCode.BAD_REQUEST);
        drafts.save(viewer.id(), submissionId, new PostFields(title, description, tag, markdown));
        return "redirect:/profile/drafts";
    }

    @CommunityAction
    @PostMapping("/drafts/{id}/delete")
    public String deleteDraft(@PathVariable UUID id, @RequestAttribute Viewer viewer) {
        drafts.remove(viewer.id(), id);
        return "redirect:/profile/drafts";
    }

    @RequireLogin
    @PostMapping("/publish")
    public String submit(@RequestParam(defaultValue = "") String title,
                         @RequestParam(defaultValue = "") String description,
                         @RequestParam(defaultValue = "") String tag,
                         @RequestParam(defaultValue = "false") boolean markdown,
                         @RequestParam(defaultValue = "") String token,
                         @RequestParam(required = false) UUID submissionId,
                         @RequestParam(required = false) List<MultipartFile> image,
                         @ModelAttribute("recruitment") Recruitment recruitment,
                         @SessionAttribute("user") GithubUser user,
                         HttpSession session, Model model, RedirectAttributes redirect) {
        if (submissionId == null || !FormToken.PUBLISH.matches(session, token)) {
            return "redirect:/publish";
        }

        // Keep the same submission ID when returning the form after validation fails.
        model.addAttribute("submissionId", submissionId);
        var fields = PostFields.from(title, description, tag, markdown);
        if (!prepareForm(model, fields, user.getId())) {
            return "publish";
        }

        TeamMapper.Team team;
        try {
            team = recruitment.validate();
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            return "publish";
        }
        List<PostImage> postImage;
        try {
            postImage = images.readAll(image);
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("gallery.invalid actor={}", user.getId());
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        try {
            if (!questions.publishBundle(fields, user.getId(), submissionId, postImage, team)) {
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
        model.addAttribute("tagGroups", tags.groups());
        editContext(model, post, false);
        fillForm(model, new PostFields(post.title(), post.description(), post.tag(), post.markdown()));
        return "publish";
    }

    @RequireLogin
    @PostMapping("/posts/{id}/edit")
    public String saveEdit(@PathVariable long id, @SessionAttribute("user") GithubUser user,
                           @RequestParam(defaultValue = "") String title,
                           @RequestParam(defaultValue = "") String description,
                           @RequestParam(defaultValue = "") String tag,
                         @RequestParam(defaultValue = "false") boolean markdown,
                           @RequestParam(defaultValue = "") String token,
                           @RequestParam(defaultValue = "false") boolean removeImage,
                           @RequestParam(required = false) List<MultipartFile> image,
                           HttpSession session, Model model) {
        var post = questions.requireOwnedPost(id, user.getId());
        if (!FormToken.PUBLISH.matches(session, token)) {
            throw new PageException(ErrorCode.EDIT_TOKEN_EXPIRED);
        }

        editContext(model, post, removeImage);
        var fields = PostFields.from(title, description, tag, markdown);
        if (!prepareForm(model, fields, user.getId())) {
            return "publish";
        }
        if (removeImage && image != null && image.stream().anyMatch(file -> !file.isEmpty())) {
            model.addAttribute("error", "请选择替换配图或删除配图。");
            return "publish";
        }

        List<PostImage> replacement;
        try {
            replacement = images.readAll(image);
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("gallery.invalid actor={}", user.getId());
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        questions.updateBundle(id, user.getId(), fields, removeImage, replacement);
        return "redirect:/posts/" + id;
    }

    private static void editContext(Model model, QuestionFeedItem post, boolean removeImage) {
        model.addAttribute("editingPost", post);
        model.addAttribute("removeImage", removeImage);
    }

    private boolean prepareForm(Model model, PostFields fields, long account) {
        fillForm(model, fields);
        model.addAttribute("tagGroups", tags.groups());
        try {
            tags.normalize(fields.tag());
        } catch (IllegalArgumentException invalid) {
            model.addAttribute("error", invalid.getMessage());
            return false;
        }
        if (fields.title().isEmpty() || fields.title().length() > 100 || fields.description().isBlank()
                || fields.description().length() > 10000 || fields.tag().length() > 100) {
            model.addAttribute("error", "请输入帖子标题和内容，标题及标签最多 100 字，内容最多 10000 字。");
            return false;
        }
        if (fields.markdown() && !inline.valid(account, fields.description())) {
            model.addAttribute("error", "正文最多插入 9 张本人上传的图片，请检查图片链接。");
            return false;
        }
        return true;
    }

    private static void fillForm(Model model, PostFields fields) {
        model.addAttribute("title", fields.title());
        model.addAttribute("description", fields.description());
        model.addAttribute("tag", fields.tag());
        model.addAttribute("useMarkdown", fields.markdown());
    }

    @GetMapping("/posts/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable long id, @RequestParam(defaultValue = "1") int slot) {
        return images.serve(id, slot);
    }
}
