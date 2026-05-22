package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import com.hub.notification.infrastructure.web.TestWebhookController;
import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
public class ServiceSenderAdapter implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(ServiceSenderAdapter.class);

    private final Optional<TestWebhookController> testWebhookController;

    public ServiceSenderAdapter(Optional<TestWebhookController> testWebhookController) {
        this.testWebhookController = testWebhookController;
    }

    @Override
    public boolean supports(Channel channel) {
        return channel == Channel.SERVICE;
    }

    @Override
    public void send(Notification notification) {
        String url = notification.getRecipient();
        log.info("Sending SERVICE webhook locally via controller for URL: {}", url);

        // Convertimos el dominio a DTO para enviar el payload estructurado al webhook
        // Orden de campos según PRD NFR-08 §1: recipient, channel, subject, body, priority, metadata
        NotificationRequest requestPayload = new NotificationRequest(
                notification.getRecipient(),
                notification.getChannel().name(), // enum → String
                notification.getSubject(),
                notification.getBody(),
                notification.getPriority().name(), // enum → String
                notification.getMetadata()
        );

        if (testWebhookController.isEmpty()) {
            log.warn("TestWebhookController is not available in the current profile. Skipping real execution for SERVICE notification.");
            return;
        }

        try {
            ResponseEntity<String> response = testWebhookController.get().receiveWebhook(requestPayload);
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new RuntimeException("Webhook endpoint returned non-successful code: " + response.getStatusCode());
            }
            log.info("SERVICE webhook sent successfully via internal controller. Status code: {}", response.getStatusCode());
        } catch (Exception e) {
            log.error("Error occurred while sending SERVICE webhook to URL {}: {}", url, e.getMessage());
            throw e; // Volvemos a lanzar la excepción para que el despachador asíncrono la capture y reprograme
        }
    }
}
