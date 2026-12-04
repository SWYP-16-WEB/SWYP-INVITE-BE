package com.swyp.invite.image.service;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.image.dto.ImageUploadRequest;
import com.swyp.invite.image.dto.ImageUploadResponse;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

@Service
public class ImageUploadService {

    private static final Map<String, String> EXTENSIONS =
            Map.of("image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp");
    private static final BigDecimal MAX_SIZE = BigDecimal.valueOf(5L * 1024 * 1024);
    private static final Duration EXPIRES_IN = Duration.ofMinutes(5);

    private final S3Presigner presigner;
    private final String bucket;

    public ImageUploadService(S3Presigner presigner, @Value("${S3_BUCKET:}") String bucket) {
        this.presigner = presigner;
        this.bucket = bucket;
    }

    public ImageUploadResponse issueUploadUrl(ImageUploadRequest request) {
        if (request.size().stripTrailingZeros().scale() > 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        if (request.size().compareTo(MAX_SIZE) > 0) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE);
        }
        String extension = EXTENSIONS.get(request.contentType());
        if (extension == null) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        if (bucket.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }

        String photoKey = "invitations/" + UUID.randomUUID() + extension;
        PresignedPutObjectRequest upload = presigner.presignPutObject(presign -> presign.signatureDuration(EXPIRES_IN)
                .putObjectRequest(object -> object.bucket(bucket).key(photoKey).contentType(request.contentType())));
        String uploadUrl = upload.url().toExternalForm();
        String photoUrl = UriComponentsBuilder.fromUriString(uploadUrl)
                .replaceQuery(null)
                .build(true)
                .toUriString();
        return new ImageUploadResponse(uploadUrl, photoKey, photoUrl);
    }
}
