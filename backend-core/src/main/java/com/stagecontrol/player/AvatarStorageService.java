package com.stagecontrol.player;

import com.stagecontrol.common.BadRequestException;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Validates and uploads player avatars to S3-compatible object storage (MinIO / Cloudflare R2).
 */
@Service
public class AvatarStorageService {

    static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;
    private static final Map<String, String> ALLOWED_MIME_TO_EXT = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/webp", "webp"
    );

    private final S3Client s3Client;
    private final String bucket;
    private final String publicBaseUrl;

    public AvatarStorageService(
            S3Client s3Client,
            @Value("${app.s3.bucket}") String bucket,
            @Value("${app.s3.public-base-url}") String publicBaseUrl) {
        this.s3Client = s3Client;
        this.bucket = bucket;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public String uploadAvatar(UUID userId, MultipartFile file, String previousObjectKey) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Avatar file is required");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new BadRequestException("Avatar exceeds maximum size of 2MB");
        }
        String contentType = file.getContentType();
        String ext = contentType != null ? ALLOWED_MIME_TO_EXT.get(contentType.toLowerCase()) : null;
        if (ext == null) {
            throw new BadRequestException("Avatar must be PNG, JPEG, or WEBP");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BadRequestException("Could not read uploaded avatar");
        }
        if (!matchesImageMagicBytes(bytes, contentType.toLowerCase())) {
            throw new BadRequestException("Avatar file contents do not match declared image type");
        }

        String objectKey = "avatars/" + userId + "/" + UUID.randomUUID() + "." + ext;
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .contentType(contentType.toLowerCase())
                        .build(),
                RequestBody.fromBytes(bytes)
        );

        if (previousObjectKey != null && !previousObjectKey.isBlank()) {
            try {
                s3Client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(bucket)
                        .key(previousObjectKey)
                        .build());
            } catch (RuntimeException ignored) {
                // Best-effort cleanup of superseded avatar object.
            }
        }
        return objectKey;
    }

    public String toPublicUrl(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        return publicBaseUrl + "/" + objectKey;
    }

    private static boolean matchesImageMagicBytes(byte[] b, String mime) {
        return switch (mime) {
            case "image/png" -> b.length >= 8
                    && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                    && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
            case "image/jpeg" -> b.length >= 3
                    && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/webp" -> b.length >= 12
                    && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                    && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
            default -> false;
        };
    }
}
