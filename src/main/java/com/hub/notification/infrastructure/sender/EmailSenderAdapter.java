package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class EmailSenderAdapter implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSenderAdapter.class);

    private final JavaMailSender mailSender;

    public EmailSenderAdapter(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public boolean supports(Channel channel) {
        return channel == Channel.EMAIL;
    }

    @Override
    public void send(Notification notification) {
        log.info("Preparing to send email to {}", notification.getRecipient());

        // Simulador de caídas físicas de red/SMTP
        if (notification.getMetadata() != null && "FAIL".equals(notification.getMetadata().get("status"))) {
            log.warn("Simulating physical SMTP server connection failure based on metadata status=FAIL");
            throw new MailSendException("Simulated SMTP connection failure");
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(notification.getRecipient());
            message.setSubject(notification.getSubject());
            message.setText(notification.getBody());
            
            // Si hay un remitente configurado por defecto o podemos omitir el from para usar el del config
            mailSender.send(message);
            log.info("Email sent successfully to {}", notification.getRecipient());
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", notification.getRecipient(), e.getMessage());
            throw e; // Lanza para reintentar de forma no bloqueante
        }
    }
}
