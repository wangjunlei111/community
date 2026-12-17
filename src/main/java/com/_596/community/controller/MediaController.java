package com._596.community.controller;

import com._596.community.exception.*;
import com._596.community.interceptor.RequireLogin;
import com._596.community.service.AccessService.Viewer;
import com._596.community.service.InlineImageService;
import com._596.community.service.PostImageService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Controller
@RequiredArgsConstructor
public class MediaController {
    private final InlineImageService inline;
    private final PostImageService images;

    @RequireLogin
    @ResponseBody
    @PostMapping("/publish/images")
    public Map<String,String> upload(@RequestParam String token, @RequestParam MultipartFile file,
                                     @RequestAttribute Viewer viewer, HttpSession session) {
        if (!FormToken.PUBLISH.matches(session,token)) throw new PageException(ErrorCode.FORBIDDEN);
        try {
            var image = images.readImage(file);
            if (image == null) throw new PageException(ErrorCode.BAD_REQUEST);
            return Map.of("url",inline.upload(viewer.id(),image));
        } catch (IOException | IllegalArgumentException e) {
            log.warn("media.rejected actor={} bytes={}",viewer.id(),file.getSize());
            throw new PageException(ErrorCode.BAD_REQUEST);
        }
    }

    @GetMapping("/media/{id}")
    public ResponseEntity<byte[]> image(@PathVariable UUID id, @RequestAttribute(required=false) Viewer viewer) {
        return inline.serve(id.toString(),viewer == null ? -1 : viewer.id());
    }
}
