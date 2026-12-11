package com._596.community.controller;

import com._596.community.dto.GithubUser;
import com._596.community.dto.PostImage;
import com._596.community.mapper.QuestionMapper;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.util.UUID;

@Controller
@RequiredArgsConstructor
public class PublishController {
    private static final String PUBLISH_TOKEN = "publishToken";
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;
    private final QuestionMapper questionMapper;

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
                         @RequestParam(required = false) MultipartFile image,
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
            model.addAttribute("error", "请输入帖子标题和内容，标题及标签最多 100 字，内容最多 10000 字。");
            return "publish";
        }

        PostImage postImage;
        try {
            postImage = readImage(image);
        } catch (IOException | IllegalArgumentException ex) {
            model.addAttribute("error", "请选择可正常打开的 JPG 或 PNG 图片，大小最多 5 MB，宽高最多 4096 像素。");
            return "publish";
        }

        try {
            int inserted = questionMapper.insert(title, description, tag, user.getId().toString(),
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

    @GetMapping("/posts/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable long id) {
        PostImage image = questionMapper.findImage(id);
        if (image == null) {
            return ResponseEntity.notFound().build();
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
