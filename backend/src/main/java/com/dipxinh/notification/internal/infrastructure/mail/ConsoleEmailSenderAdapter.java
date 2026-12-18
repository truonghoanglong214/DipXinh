package com.dipxinh.notification.internal.infrastructure.mail;

import com.dipxinh.notification.internal.application.port.out.EmailSenderPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ConsoleEmailSenderAdapter implements EmailSenderPort {

    private static final Logger log = LoggerFactory.getLogger(ConsoleEmailSenderAdapter.class);

    @Override
    public void send(String toEmail, String subject, String htmlBody, String textBody) {
        log.info("[MAIL-LOG-ONLY] to={} subject={}", toEmail, subject);
    }
}
