package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.exception.PageException;
import com._596.community.interceptor.RequireLogin;
import com._596.community.dto.PostImage;
import com._596.community.dto.QuestionFeedItem;
import com._596.community.mapper.QuestionMapper;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.util.WebUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class PublishController {
    private static final String PUBLISH_TOKEN = "publishToken";
    private static final String IMAGE_ERROR = "请选择可正常打开的 JPG 或 PNG 图片，大小最多 5 MB，宽高最多 4096 像素。";
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;
    private final QuestionMapper questionMapper;

    @RequireLogin
    @GetMapping("/publish")
    public String publish(HttpSession session, Model model) {
        ensureFormToken(session);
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
        if (submissionId == null || token.isBlank() || !token.equals(session.getAttribute(PUBLISH_TOKEN))) {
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
            postImage = readImage(image);
        } catch (IOException | IllegalArgumentException ex) {
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        try {
            int inserted = questionMapper.insert(fields.title(), fields.description(), fields.tag(), user.getId().toString(),
                    System.currentTimeMillis(), submissionId.toString(),
                    postImage == null ? null : postImage.contentType(), postImage == null ? null : postImage.content());
            if (inserted != 1) {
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
        var post = requireOwnedPost(id, user);
        ensureFormToken(session);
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
        var post = requireOwnedPost(id, user);
        if (!token.equals(session.getAttribute(PUBLISH_TOKEN))) {
            throw new PageException(HttpStatus.FORBIDDEN, "编辑表单已失效，请重新打开编辑页。");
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
            replacement = readImage(image);
        } catch (IOException | IllegalArgumentException ex) {
            model.addAttribute("error", IMAGE_ERROR);
            return "publish";
        }

        int updated = questionMapper.updateOwned(id, user.getId().toString(), fields.title(),
                fields.description(), fields.tag(), System.currentTimeMillis(), removeImage || replacement != null,
                replacement == null ? null : replacement.contentType(),
                replacement == null ? null : replacement.content());
        if (updated != 1) {
            throw new PageException(HttpStatus.FORBIDDEN, "只有作者可以编辑这篇帖子。");
        }
        return "redirect:/posts/" + id;
    }

    private QuestionFeedItem requireOwnedPost(long id, GithubUser user) {
        var post = questionMapper.findPost(id);
        if (post == null) {
            throw new PageException(HttpStatus.NOT_FOUND, "这篇帖子不存在。");
        }
        if (!post.isOwnedBy(user.getId())) {
            throw new PageException(HttpStatus.FORBIDDEN, "只有作者可以编辑这篇帖子。");
        }
        return post;
    }

    private static void ensureFormToken(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(PUBLISH_TOKEN) == null) {
                session.setAttribute(PUBLISH_TOKEN, UUID.randomUUID().toString());
            }
        }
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

    private record PostFields(String title, String description, String tag) {
        static PostFields from(String title, String description, String tag) {
            return new PostFields(title.strip(), description.strip(), tag.strip());
        }
    }

    @GetMapping("/posts/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable long id) {
        PostImage image = questionMapper.findImage(id);
        if (image == null) {
            throw new PageException(HttpStatus.NOT_FOUND, "这篇帖子的配图不存在。");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .body(image.content());
    }

    private static PostImage readImage(MultipartFile image) throws IOException {
        if (image == null || image.isEmpty()) {
            return null;
        }
        if (image.getSize() > MAX_IMAGE_BYTES) {
            throw new IOException("Image exceeds the upload limit");
        }

        try (var stream = image.getInputStream(); var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Unsupported image");
            }

            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                String contentType;
                if ("JPEG".equalsIgnoreCase(format)) {
                    contentType = MediaType.IMAGE_JPEG_VALUE;
                } else if ("PNG".equalsIgnoreCase(format)) {
                    contentType = MediaType.IMAGE_PNG_VALUE;
                } else {
                    throw new IOException("Unsupported image format");
                }

                reader.setInput(input, true, true);
                if (reader.getWidth(0) > MAX_IMAGE_DIMENSION || reader.getHeight(0) > MAX_IMAGE_DIMENSION) {
                    throw new IOException("Image dimensions exceed the upload limit");
                }
                reader.read(0);
                return new PostImage(contentType, image.getBytes());
            } finally {
                reader.dispose();
            }
        }
    }
}
