package com.swyp.invite.image.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.image.service.UnattachedPhotoCleanupJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = "app.image.unattached-cleanup.enabled=true")
@Import(TestcontainersConfiguration.class)
class UnattachedPhotoCleanupConfigTest {

    @Autowired
    private ObjectProvider<UnattachedPhotoCleanupJob> registered;

    @Test
    void 스위치를_켜면_작업이_등록된다() {
        assertThat(registered.getIfAvailable()).isNotNull();
    }
}
