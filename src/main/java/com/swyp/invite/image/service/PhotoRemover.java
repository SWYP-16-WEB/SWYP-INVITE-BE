package com.swyp.invite.image.service;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Component
public class PhotoRemover {

    private final S3PhotoDeletionService deletion;

    @Autowired
    public PhotoRemover(@Value("${S3_BUCKET:}") String bucket, @Value("${AWS_REGION:ap-northeast-2}") String region) {
        this(new S3PhotoDeletionService(
                S3Client.builder()
                        .region(Region.of(region))
                        .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(10)))
                        .build(),
                bucket,
                region));
    }

    public PhotoRemover(S3PhotoDeletionService deletion) {
        this.deletion = deletion;
    }

    public void delete(String photoUrl) {
        deletion.delete(photoUrl);
    }
}
