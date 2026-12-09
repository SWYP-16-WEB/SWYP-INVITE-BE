package com.swyp.invite.image.service;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Service
public class UploadedPhotoVerifier {

    private static final Pattern KEY = Pattern.compile(
            "invitations/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)");

    private static final long MAX_SIZE = 5L * 1024 * 1024;

    private static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final S3Client s3;
    private final String bucket;
    private final String region;

    public UploadedPhotoVerifier(
            @Qualifier("photoS3Client") S3Client s3,
            @Value("${S3_BUCKET:}") String bucket,
            @Value("${AWS_REGION:ap-northeast-2}") String region) {
        this.s3 = s3;
        this.bucket = bucket;
        this.region = region;
    }

    public static ApiException invalidKey() {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "photoKey", "사진을 다시 올려 주세요");
    }

    public String verify(String photoKey) {
        if (!KEY.matcher(photoKey).matches()) {
            throw invalidKey();
        }
        if (bucket.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        HeadObjectResponse uploaded = head(photoKey);
        if (uploaded.contentLength() == null || uploaded.contentLength() > MAX_SIZE) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE);
        }
        if (!CONTENT_TYPES.contains(uploaded.contentType())) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        }
        return urlOf(bucket, region, photoKey);
    }

    public static String urlOf(String bucket, String region, String photoKey) {
        return "https://" + bucket + ".s3." + region + ".amazonaws.com/" + photoKey;
    }

    private HeadObjectResponse head(String photoKey) {
        try {
            return s3.headObject(
                    HeadObjectRequest.builder().bucket(bucket).key(photoKey).build());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw invalidKey();
            }
            throw e;
        }
    }
}
