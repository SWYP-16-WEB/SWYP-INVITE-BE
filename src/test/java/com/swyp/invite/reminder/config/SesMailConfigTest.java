package com.swyp.invite.reminder.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.swyp.invite.reminder.service.ReminderEmailSender;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

class SesMailConfigTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(SesMailConfig.class);

    @Test
    void 기본_비활성화이면_발신주소나_AWS설정_없이_시작한다() {
        runner.run(context -> {
            assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(SesV2Client.class)
                    .doesNotHaveBean(ReminderEmailSender.class);
        });
    }

    @Test
    void 명시적으로_비활성화하면_메일_설정은_필요없다() {
        runner.withPropertyValues("app.mail.ses.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReminderEmailSender.class));
    }

    @Test
    void 활성화하면_클라이언트와_전송_빈을_만든다() {
        runner.withPropertyValues(
                        "app.mail.ses.enabled=true",
                        "app.mail.ses.region=ap-northeast-2",
                        "app.mail.ses.from-email=sender@example.com")
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(SesV2Client.class)
                        .hasSingleBean(ReminderEmailSender.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-address", "sender@example.com\r\nBcc:other@example.com"})
    void 활성화_상태에서_발신주소가_없거나_잘못되면_시작에_실패한다(String from) {
        runner.withPropertyValues(
                        "app.mail.ses.enabled=true",
                        "app.mail.ses.region=ap-northeast-2",
                        "app.mail.ses.from-email=" + from)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 활성화_상태에서_리전이_없으면_시작에_실패한다() {
        runner.withPropertyValues("app.mail.ses.enabled=true", "app.mail.ses.from-email=sender@example.com")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 재시도할_수_있는_503응답도_SDK에서_자동_재전송하지_않는다() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            byte[] response = "{\"message\":\"temporary failure\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(503, response.length);
            try (var out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        server.start();
        try (SesV2Client client = SesMailConfig.clientBuilder(
                        new SesMailProperties("ap-northeast-2", "sender@example.com"))
                .credentialsProvider(
                        StaticCredentialsProvider.create(AwsBasicCredentials.create("test-key", "test-secret")))
                .endpointOverride(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                .build()) {
            ReminderEmailSender sender = new ReminderEmailSender(client, "sender@example.com");
            assertThatThrownBy(() -> sender.send("guest@example.com", "제목", "본문"))
                    .isInstanceOf(SesV2Exception.class);
            assertThat(calls).hasValue(1);
        } finally {
            server.stop(0);
        }
    }
}
