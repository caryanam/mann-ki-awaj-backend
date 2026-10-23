package com.mka.service.impl;

import com.mka.service.EmailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.Executor;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

    @Qualifier("mailExecutor")
    private final Executor mailExecutor;

    @Value("${spring.mail.username:noreply@mannkiaavaj.com}")
    private String fromEmail;

    @Override
    public void sendVerificationOtp(String toEmail, String otp) {
        sendEmail(
                toEmail,
                "Mann Ki Aavaj - Email Verification",
                "Hello,\n\nYour verification OTP is: " + otp + "\n\nThis OTP is valid for 15 minutes.\n\nRegards,\nMann Ki Aavaj Team"
        );
    }

    @Override
    public void sendEmail(String toEmail, String subject, String body) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchAsync(toEmail, subject, body);
                }
            });
        } else {
            dispatchAsync(toEmail, subject, body);
        }
    }

    private void dispatchAsync(String toEmail, String subject, String body) {
        mailExecutor.execute(() -> doSendEmail(toEmail, subject, body));
    }

    private void doSendEmail(String toEmail, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmail);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            log.info("Email sent successfully to {}", toEmail);
        } catch (Exception e) {
            log.warn("SMTP Error sending mail to {}: {}", toEmail, e.getMessage());
        }
    }
}
