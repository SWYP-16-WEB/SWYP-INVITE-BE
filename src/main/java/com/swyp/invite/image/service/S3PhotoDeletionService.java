package com.swyp.invite.image.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;

@Slf4j
public class S3PhotoDeletionService {
    private static final Pattern KEY = Pattern.compile(
            "invitations/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)");
    private final S3Client s3;
    private final String bucket;
    private final String region;

    public S3PhotoDeletionService(S3Client s3, String bucket, String region) {
        this.s3 = s3;
        this.bucket = bucket;
        this.region = region;
    }

    public void delete(String photoUrl) {
        String key = keyOf(photoUrl);
        if (key == null) {
            return;
        }
        String status = s3.getBucketVersioning(
                        GetBucketVersioningRequest.builder().bucket(bucket).build())
                .statusAsString();
        if (status == null || status.isEmpty()) {
            var response = s3.deleteObject(
                    DeleteObjectRequest.builder().bucket(bucket).key(key).build());
            if (Boolean.TRUE.equals(response.deleteMarker())) {
                throw new IllegalStateException("Bucket versioning changed during deletion");
            }
            return;
        }
        if (!status.equals("Enabled") && !status.equals("Suspended")) {
            throw new IllegalStateException("Unsupported bucket versioning state");
        }
        for (String version : versions(key)) {
            s3.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .versionId(version)
                    .build());
        }
        if (!versions(key).isEmpty()) {
            throw new IllegalStateException("Photo versions remain after deletion");
        }
    }

    private String keyOf(String url) {
        if (url == null) {
            return null;
        }
        URI uri = URI.create(url);
        String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);
        if (host == null || !(host.equals("amazonaws.com") || host.endsWith(".amazonaws.com"))) {
            log.info("Photo deletion skipped: not an S3 URL, host={}", host);
            return null;
        }
        if (bucket == null || bucket.isBlank()) {
            throw new IllegalStateException("Photo bucket is not set");
        }
        String path = uri.getRawPath();
        String key;
        if (host.startsWith(bucket + ".s3.") || host.startsWith(bucket + ".s3-")) {
            key = path.startsWith("/") ? path.substring(1) : path;
        } else if ((host.startsWith("s3.") || host.startsWith("s3-")) && path.startsWith("/" + bucket + "/")) {
            key = path.substring(bucket.length() + 2);
        } else {
            log.warn("Photo deletion skipped: not the configured bucket, host={}, path={}", host, path);
            return null;
        }
        if (!"https".equals(uri.getScheme())
                || uri.getRawUserInfo() != null
                || uri.getPort() != -1
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid photo URL");
        }
        return key;
    }

    private List<String> versions(String key) {
        List<String> versions = new ArrayList<>();
        String keyMarker = null;
        String versionMarker = null;
        do {
            var response = s3.listObjectVersions(ListObjectVersionsRequest.builder()
                    .bucket(bucket)
                    .prefix(key)
                    .keyMarker(keyMarker)
                    .versionIdMarker(versionMarker)
                    .build());
            response.versions().stream()
                    .filter(version -> key.equals(version.key()))
                    .forEach(version -> versions.add(requireVersion(version.versionId())));
            response.deleteMarkers().stream()
                    .filter(marker -> key.equals(marker.key()))
                    .forEach(marker -> versions.add(requireVersion(marker.versionId())));
            if (!Boolean.TRUE.equals(response.isTruncated())) {
                return versions;
            }
            String nextKey = response.nextKeyMarker();
            String nextVersion = response.nextVersionIdMarker();
            if (nextKey == null || (Objects.equals(keyMarker, nextKey) && Objects.equals(versionMarker, nextVersion))) {
                throw new IllegalStateException("Invalid version pagination");
            }
            keyMarker = nextKey;
            versionMarker = nextVersion;
        } while (true);
    }

    private String requireVersion(String version) {
        if (version == null || version.isBlank()) {
            throw new IllegalStateException("Missing object version ID");
        }
        return version;
    }
}
