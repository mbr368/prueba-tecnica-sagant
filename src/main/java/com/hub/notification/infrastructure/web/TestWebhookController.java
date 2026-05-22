package com.hub.notification.infrastructure.web;

import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhook")
@Profile({"test", "dev"})
public class TestWebhookController {

    private static final Logger log = LoggerFactory.getLogger(TestWebhookController.class);

    @PostMapping
    public ResponseEntity<String> receiveWebhook(@RequestBody NotificationRequest request) {
        log.info("Received testing webhook dispatch for recipient: {}", request.recipient());

        if (request.metadata() != null && "FAIL".equals(request.metadata().get("status"))) {
            log.warn("Simulating 500 Internal Server Error webhook failure based on metadata status=FAIL");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Simulated webhook failure");
        }

        log.info("Webhook processed successfully");
        return ResponseEntity.ok("Webhook processed successfully");
    }
}
