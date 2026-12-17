package com._596.community.storage;

import com._596.community.dto.PostImage;
import java.net.URI;

public interface StorageProvider {
    String type();
    void put(String key, PostImage image);
    byte[] read(String key);
    void delete(String key);
    default URI preview(String key) { return null; }
}
