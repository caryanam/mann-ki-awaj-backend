package com.mka.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceImplTest {

    @Mock
    private JavaMailSender mailSender;

    private Executor synchronousExecutor = Runnable::run;

    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailServiceImpl(mailSender, synchronousExecutor);
    }

    @Test
    void sendEmail_Success_DispatchesMessage() {
        emailService.sendEmail("recipient@example.com", "Test Subject", "Test Body");

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(messageCaptor.capture());

        SimpleMailMessage captured = messageCaptor.getValue();
        assertEquals("recipient@example.com", captured.getTo()[0]);
        assertEquals("Test Subject", captured.getSubject());
        assertEquals("Test Body", captured.getText());
    }

    @Test
    void sendEmail_SmtpFailure_CatchesExceptionAndLeavesNoSideEffects() {
        doThrow(new MailSendException("SMTP connection refused: mail.awaazmanki.com:587"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        // Must handle the SMTP failure gracefully without bubbling up or interrupting application flow
        assertDoesNotThrow(() ->
                emailService.sendEmail("recipient@example.com", "Failed Subject", "Body")
        );

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }
}
