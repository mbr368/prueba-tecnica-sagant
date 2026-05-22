package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;

@Component
public class ServiceSenderAdapter implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(ServiceSenderAdapter.class);

    private final RestTemplate restTemplate;

    public ServiceSenderAdapter(RestTemplateBuilder restTemplateBuilder) {
        // Configuramos timeouts rigurosos de 5 segundos para evitar bloqueos prolongados
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofSeconds(5))
                .setReadTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public boolean supports(Channel channel) {
        return channel == Channel.SERVICE;
    }

    @Override
    public void send(Notification notification) {
        String url = notification.getRecipient();
        log.info("Sending SERVICE webhook to URL: {}", url);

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

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<NotificationRequest> requestEntity = new HttpEntity<>(requestPayload, headers);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(url, requestEntity, String.class);
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new RuntimeException("Webhook endpoint returned non-successful code: " + response.getStatusCode());
            }
            log.info("SERVICE webhook sent successfully to URL. Status code: {}", response.getStatusCode());
        } catch (Exception e) {
            log.error("Error occurred while sending SERVICE webhook to URL {}: {}", url, e.getMessage());
            throw e; // Volvemos a lanzar la excepción para que el despachador asíncrono la capture y reprograme
        }
    }
}
