package com._596.community;

import com._596.community.dto.PostImage;
import com._596.community.storage.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronization;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class StorageTests {
    @Test
    void rollbackCompensatesFileWrite(@TempDir Path path) {
        var store = new MediaStore(List.of(new LocalStorage(path.toString())), "local");
        TransactionSynchronizationManager.initSynchronization();
        try {
            String key = store.save(new PostImage("image/png",new byte[]{1}));
            var file = path.resolve(key.substring(6));
            assertTrue(Files.exists(file));
            TransactionSynchronizationManager.getSynchronizations().forEach(callback ->
                    callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            assertFalse(Files.exists(file));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void s3UsesPrivateSignedRequestsAndExpiringLinks() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var auth = new AtomicReference<String>();
        byte[] image = {7,8,9};
        server.createContext("/test-bucket/photo", request -> {
            try (request) {
                auth.set(request.getRequestHeaders().getFirst("Authorization"));
                request.getRequestBody().readAllBytes();
                if (request.getRequestMethod().equals("GET")) {
                    request.sendResponseHeaders(200,image.length);
                    request.getResponseBody().write(image);
                } else request.sendResponseHeaders(200,-1);
            }
        });
        server.start();
        String access = System.setProperty("aws.accessKeyId","test-id");
        String secret = System.setProperty("aws.secretAccessKey","test-secret");
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
        try (var storage = new S3Storage("test-bucket","us-east-1",endpoint,120)) {
            storage.put("photo",new PostImage("image/png",image));
            assertTrue(auth.get().contains("Credential=test-id/"));
            assertArrayEquals(image,storage.read("photo"));
            String link = storage.preview("photo").toString();
            assertTrue(link.startsWith(endpoint+"/test-bucket/photo?"));
            assertTrue(link.contains("X-Amz-Expires=120") && link.contains("X-Amz-Signature="));
            assertFalse(link.contains("test-secret"));
            storage.delete("photo");
        } finally {
            server.stop(0);
            restore("aws.accessKeyId",access);
            restore("aws.secretAccessKey",secret);
        }
    }

    private static void restore(String key, String value) {
        if (value == null) System.clearProperty(key);
        else System.setProperty(key,value);
    }
}
