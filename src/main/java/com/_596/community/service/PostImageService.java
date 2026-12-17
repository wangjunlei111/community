package com._596.community.service;

import com._596.community.dto.PostImage;
import com._596.community.exception.ErrorCode;
import com._596.community.exception.PageException;
import com._596.community.mapper.QuestionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class PostImageService {
    private final QuestionMapper questionMapper;
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;

    private final GalleryService gallery;
    private final com._596.community.storage.MediaStore storage;

    public PostImage find(long id) { return find(id, 1); }

    public PostImage find(long id, int slot) {
        var pic = gallery.find(id,slot);
        if (pic.key()!=null) return new PostImage(pic.mime(),storage.read(pic.key()));
        return legacy(id,slot);
    }

    public org.springframework.http.ResponseEntity<byte[]> serve(long id, int slot) {
        var pic = gallery.find(id,slot);
        return pic.key()==null ? storage.response(legacy(id,slot)) : storage.serve(pic.key(),pic.mime());
    }

    private PostImage legacy(long id, int slot) {
        var image = slot==1 ? questionMapper.findImage(id) : questionMapper.extraImage(id,slot);
        if (image == null || image.content() == null) throw new PageException(ErrorCode.IMAGE_NOT_FOUND);
        return image;
    }

    public List<PostImage> readAll(List<MultipartFile> files) throws IOException {
        if (files == null) return List.of();
        if (files.size() > 9) throw new IOException("Too many images");
        List<PostImage> images = new ArrayList<>();
        for (var file : files) {
            PostImage image = readImage(file);
            if (image != null) images.add(image);
        }
        return images;
    }

    public PostImage readImage(MultipartFile image) throws IOException {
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
