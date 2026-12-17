package com._596.community.storage;

import com._596.community.dto.PostImage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import java.net.URI;
import java.time.Duration;

@Component
@ConditionalOnProperty(name="community.media.s3.bucket")
public class S3Storage implements StorageProvider, AutoCloseable {
    private final String bucket;
    private final S3Client client;
    private final S3Presigner signer;
    private final Duration lifetime;

    public S3Storage(@Value("${community.media.s3.bucket}") String bucket,
                     @Value("${community.media.s3.region:us-east-1}") String region,
                     @Value("${community.media.s3.endpoint:}") String endpoint,
                     @Value("${community.media.s3.seconds:300}") int seconds) {
        if (bucket.isBlank() || seconds < 1 || seconds > 3600) throw new IllegalArgumentException("Invalid S3 settings");
        this.bucket = bucket;
        lifetime = Duration.ofSeconds(seconds);
        var config = S3Configuration.builder().pathStyleAccessEnabled(!endpoint.isBlank()).build();
        var builder = S3Client.builder().region(Region.of(region)).serviceConfiguration(config)
                .overrideConfiguration(o -> o.apiCallTimeout(Duration.ofSeconds(30)));
        var presigner = S3Presigner.builder().region(Region.of(region)).serviceConfiguration(config);
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
            presigner.endpointOverride(URI.create(endpoint));
        }
        client = builder.build();
        signer = presigner.build();
    }

    public String type() { return "s3"; }

    public void put(String key, PostImage image) {
        client.putObject(b -> b.bucket(bucket).key(key).contentType(image.contentType()), RequestBody.fromBytes(image.content()));
    }

    public byte[] read(String key) {
        return client.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray();
    }

    public URI preview(String key) {
        return URI.create(signer.presignGetObject(b -> b.signatureDuration(lifetime)
                .getObjectRequest(g -> g.bucket(bucket).key(key))).url().toString());
    }

    public void delete(String key) { client.deleteObject(b -> b.bucket(bucket).key(key)); }

    public void close() { signer.close(); client.close(); }
}
