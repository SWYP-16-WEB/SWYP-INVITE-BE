package com.swyp.invite.reminder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

class ReminderEmailSenderTest {
    private final SesV2Client client = mock(SesV2Client.class);
    private final ReminderEmailSender sender = new ReminderEmailSender(client, "sender@example.com");

    @Test
    void 수신자_한명에게_원문_제목과_본문만_UTF8_텍스트로_전송한다() {
        given(client.sendEmail(any(SendEmailRequest.class)))
                .willReturn(
                        SendEmailResponse.builder().messageId("ses-message-1").build());

        String id = sender.send("guest@example.com", " 모임 알림 ", " 첫 줄\n둘째 줄 <b>그대로</b> ");

        assertThat(id).isEqualTo("ses-message-1");
        ArgumentCaptor<SendEmailRequest> capture = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(client).sendEmail(capture.capture());
        SendEmailRequest request = capture.getValue();
        assertThat(request.fromEmailAddress()).isEqualTo("sender@example.com");
        assertThat(request.destination().toAddresses()).containsExactly("guest@example.com");
        assertThat(request.destination().ccAddresses()).isEmpty();
        assertThat(request.destination().bccAddresses()).isEmpty();
        assertThat(request.content().simple().subject().data()).isEqualTo(" 모임 알림 ");
        assertThat(request.content().simple().subject().charset()).isEqualTo("UTF-8");
        assertThat(request.content().simple().body().text().data()).isEqualTo(" 첫 줄\n둘째 줄 <b>그대로</b> ");
        assertThat(request.content().simple().body().text().charset()).isEqualTo("UTF-8");
        assertThat(request.content().simple().body().html()).isNull();
        assertThat(request.content().template()).isNull();
        assertThat(request.content().raw()).isNull();
        verifyNoMoreInteractions(client);
    }

    @Test
    void SES_실패를_성공으로_바꾸거나_전송을_반복하지_않는다() {
        var failure = SesV2Exception.builder().message("전송 거절").statusCode(400).build();
        given(client.sendEmail(any(SendEmailRequest.class))).willThrow(failure);
        assertThatThrownBy(() -> sender.send("guest@example.com", "제목", "본문")).isSameAs(failure);
        verify(client).sendEmail(any(SendEmailRequest.class));
        verifyNoMoreInteractions(client);
    }

    @Test
    void 네트워크나_자격증명_오류를_호출자에게_전달한다() {
        SdkClientException failure = SdkClientException.create("연결 실패");
        given(client.sendEmail(any(SendEmailRequest.class))).willThrow(failure);
        assertThatThrownBy(() -> sender.send("guest@example.com", "제목", "본문")).isSameAs(failure);
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "NULL|제목|본문",
                "''|제목|본문",
                "'  '|제목|본문",
                "guest@example.com|NULL|본문",
                "guest@example.com|'  '|본문",
                "guest@example.com|제목|NULL",
                "guest@example.com|제목|'  '"
            },
            delimiter = '|',
            nullValues = "NULL")
    void 비어_있는_입력은_SDK를_호출하지_않는다(String recipient, String title, String message) {
        assertThatThrownBy(() -> sender.send(recipient, title, message)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(client);
    }
}
