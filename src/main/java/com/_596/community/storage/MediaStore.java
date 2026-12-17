package com._596.community.storage;

import com._596.community.dto.PostImage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;
import java.util.*;

@Service
@Slf4j
public class MediaStore {
    private final Map<String,StorageProvider> providers = new HashMap<>();
    private final StorageProvider target;

    public MediaStore(List<StorageProvider> available, @Value("${community.media.provider:local}") String type) {
        available.forEach(p -> providers.put(p.type(), p));
        target = Objects.requireNonNull(providers.get(type), "Missing storage provider configuration");
    }

    public String prefix() { return target.type() + "/"; }

    public String save(PostImage image) {
        String id = UUID.randomUUID().toString();
        String key = prefix() + id;
        target.put(id, image);
        // 数据库事务回滚时补偿删除新对象。旧对象只在替换成功提交后清理。
        cleanup(key, TransactionSynchronization.STATUS_ROLLED_BACK);
        log.info("media.put provider={} bytes={}", target.type(), image.content().length);
        return key;
    }

    public void replaced(String key) { cleanup(key, TransactionSynchronization.STATUS_COMMITTED); }

    private void cleanup(String key, int when) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if (status != when) return;
                try { provider(key).delete(id(key)); }
                catch (RuntimeException e) { log.warn("media.cleanup failed key={} type={}",key,e.getClass().getSimpleName()); }
            }
        });
    }

    private StorageProvider provider(String key) {
        return Objects.requireNonNull(providers.get(key.substring(0,key.indexOf('/'))), "Storage unavailable");
    }

    private String id(String key) { return key.substring(key.indexOf('/') + 1); }

    public byte[] read(String key) { return provider(key).read(id(key)); }

    public ResponseEntity<byte[]> serve(String key, String mime) {
        var url = provider(key).preview(id(key));
        if (url != null) return ResponseEntity.status(HttpStatus.FOUND).location(url).cacheControl(CacheControl.noStore()).build();
        return response(new PostImage(mime, read(key)));
    }

    public ResponseEntity<byte[]> response(PostImage image) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options","nosniff")
                .contentType(MediaType.parseMediaType(image.contentType())).body(image.content());
    }
}
