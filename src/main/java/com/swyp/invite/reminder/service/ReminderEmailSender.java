package com.swyp.invite.reminder.service;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.Body;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.Destination;
import software.amazon.awssdk.services.sesv2.model.EmailContent;
import software.amazon.awssdk.services.sesv2.model.Message;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;

@RequiredArgsConstructor
public class ReminderEmailSender {
    private final SesV2Client client;
    private final String fromEmail;

    public String send(String recipient, String title, String message) {
        if (recipient == null
                || recipient.isBlank()
                || title == null
                || title.isBlank()
                || message == null
                || message.isBlank()) {
            throw new IllegalArgumentException("수신자, 제목, 본문을 모두 입력해야 합니다");
        }
        Content subject = Content.builder().charset("UTF-8").data(title).build();
        Content text = Content.builder().charset("UTF-8").data(message).build();
        Message email = Message.builder()
                .subject(subject)
                .body(Body.builder().text(text).build())
                .build();
        SendEmailRequest request = SendEmailRequest.builder()
                .fromEmailAddress(fromEmail)
                .destination(Destination.builder().toAddresses(recipient).build())
                .content(EmailContent.builder().simple(email).build())
                .build();
        return client.sendEmail(request).messageId();
    }
}
