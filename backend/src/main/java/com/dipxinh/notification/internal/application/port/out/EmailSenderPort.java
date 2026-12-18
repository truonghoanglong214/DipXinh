package com.dipxinh.notification.internal.application.port.out;

public interface EmailSenderPort {

    void send(String toEmail, String subject, String htmlBody, String textBody);
}
