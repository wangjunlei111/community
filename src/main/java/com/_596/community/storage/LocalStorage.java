package com._596.community.storage;

import com._596.community.dto.PostImage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.file.*;

@Component
public class LocalStorage implements StorageProvider {
    private final Path root;

    public LocalStorage(@Value("${community.media.directory:./data/media}") String directory) {
        root = Path.of(directory).toAbsolutePath().normalize();
    }

    public String type() { return "local"; }

    private Path file(String key) {
        if (!key.matches("[0-9a-f-]{36}")) throw new IllegalArgumentException("Invalid image key");
        return root.resolve(key);
    }

    public void put(String key, PostImage image) {
        try {
            Files.createDirectories(root);
            Files.write(file(key), image.content(), StandardOpenOption.CREATE_NEW);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public byte[] read(String key) {
        try { return Files.readAllBytes(file(key)); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public void delete(String key) {
        try { Files.deleteIfExists(file(key)); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
