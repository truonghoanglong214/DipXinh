package com.dipxinh.notification.internal.infrastructure.mail;

import com.dipxinh.notification.internal.application.port.out.EmailSenderPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration
public class MailConfig {

    @Bean
    @ConditionalOnBean(JavaMailSender.class)
    @ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
    public EmailSenderPort smtpEmailSenderAdapter(
        JavaMailSender mailSender,
        @Value("${app.mail.from:no-reply@dipxinh.vn}") String fromAddress
    ) {
        return new SmtpEmailSenderAdapter(mailSender, fromAddress);
    }

    @Bean
    @ConditionalOnMissingBean(EmailSenderPort.class)
    public EmailSenderPort consoleEmailSenderAdapter() {
        return new ConsoleEmailSenderAdapter();
    }
}
