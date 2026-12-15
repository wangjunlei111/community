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

@Service
@RequiredArgsConstructor
public class PostImageService {
    private final QuestionMapper questionMapper;
    private static final long MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;

    public PostImage find(long id) {
        PostImage image = questionMapper.findImage(id);
        if (image == null) {
            throw new PageException(ErrorCode.IMAGE_NOT_FOUND);
        }
        return image;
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
