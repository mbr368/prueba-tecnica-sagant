package com.hub.notification.domain;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.hub.notification.domain.exception.InvalidRecipientFormatException;
import com.hub.notification.domain.exception.InvalidNotificationMetadataException;

class NotificationTest {

    @Test
    void testValidNotification() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        assertThat(notification.getRecipient()).isEqualTo("test@example.com");
    }

    @Test
    void testInvalidRecipient() {
        assertThrows(InvalidRecipientFormatException.class, () -> 
            new Notification("invalid-email", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null));
    }

    @Test
    void testMetadataParsing() {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("max_attempts", "5");
        metadata.put("retry_delay", "60");
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, metadata);
        
        assertThat(notification.getMaxRetries()).isEqualTo(5);
        assertThat(notification.getRetryDelay()).isEqualTo(60);
    }
    
    @Test
    void testLogFormat() {
        Notification notif = new Notification("any-logger", "Subject", "Body", Priority.MEDIUM, Channel.LOG, null);
        assertThat(notif.getRecipient()).isEqualTo("any-logger");
        
        assertThrows(InvalidRecipientFormatException.class, () -> 
            new Notification("", "Subject", "Body", Priority.MEDIUM, Channel.LOG, null));
    }
    
    @Test
    void testServiceFormat() {
        Map<String, String> meta = new HashMap<>();
        meta.put("service", "WHATSAPP");
        meta.put("apikey", "key");
        meta.put("url", "http://valid-url.com");
        Notification notif = new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, meta);
        assertThat(notif.getRecipient()).isEqualTo("http://valid-url.com");
        
        // Validation: Recipient protocol
        assertThrows(InvalidRecipientFormatException.class, () -> 
            new Notification("ftp://invalid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, meta));
            
        // Validation: Recipient null/blank
        assertThrows(InvalidRecipientFormatException.class, () -> 
            new Notification(null, "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, meta));

        // Validation: Recipient without host
        assertThrows(InvalidRecipientFormatException.class, () -> 
            new Notification("http://", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, meta));
            
        // Validation: Metadata is null
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, null));

        // Validation: Invalid Service (must be WHATSAPP or TELEGRAM)
        Map<String, String> metaInvalidService = new HashMap<>(meta);
        metaInvalidService.put("service", "INVALID");
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, metaInvalidService));
            
        // Validation: Valid Service (TELEGRAM)
        Map<String, String> metaTelegram = new HashMap<>(meta);
        metaTelegram.put("service", "TELEGRAM");
        Notification telegramNotif = new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, metaTelegram);
        assertThat(telegramNotif.getRecipient()).isEqualTo("http://valid-url.com");

        // Validation: Null Apikey
        Map<String, String> metaNullKey = new HashMap<>(meta);
        metaNullKey.remove("apikey");
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, metaNullKey));
            
        // Validation: Null Url
        Map<String, String> metaNullUrl = new HashMap<>(meta);
        metaNullUrl.remove("url");
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("http://valid-url.com", "Subject", "Body", Priority.MEDIUM, Channel.SERVICE, metaNullUrl));
    }
    
    @Test
    void testConstructorValidations() {
        // Channel null
        assertThrows(com.hub.notification.domain.exception.InvalidNotificationException.class, () -> 
            new Notification("test@test.com", "Subject", "Body", Priority.MEDIUM, null, null));
            
        // Priority null
        assertThrows(com.hub.notification.domain.exception.InvalidNotificationException.class, () -> 
            new Notification("test@test.com", "Subject", "Body", null, Channel.EMAIL, null));
            
        // Subject null/blank
        assertThrows(com.hub.notification.domain.exception.InvalidNotificationException.class, () -> 
            new Notification("test@test.com", "   ", "Body", Priority.MEDIUM, Channel.EMAIL, null));
            
        // Body null/blank
        assertThrows(com.hub.notification.domain.exception.InvalidNotificationException.class, () -> 
            new Notification("test@test.com", "Subject", "", Priority.MEDIUM, Channel.EMAIL, null));
    }
    
    @Test
    void testRetryMetadataValidation() {
        Map<String, String> meta = new HashMap<>();
        meta.put("max_attempts", "15"); // Out of bounds
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));
            
        meta.put("max_attempts", "-1"); // Out of bounds negative
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));
            
        meta.put("max_attempts", "invalid"); // Not a number
        assertThrows(NumberFormatException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));

        meta.clear();
        meta.put("retry_delay", "3000"); // Out of bounds
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));
            
        meta.put("retry_delay", "-1"); // Out of bounds negative
        assertThrows(InvalidNotificationMetadataException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));
            
        meta.put("retry_delay", "invalid"); // Not a number
        assertThrows(NumberFormatException.class, () -> 
            new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, meta));
    }

    @Test
    void testFullConstructor() {
        Map<String, String> meta = new HashMap<>();
        meta.put("max_attempts", "3");
        
        java.util.UUID id = java.util.UUID.randomUUID();
        java.time.LocalDateTime createdAt = java.time.LocalDateTime.now();
        java.time.LocalDateTime updatedAt = java.time.LocalDateTime.now();
        
        Notification notif = new Notification(id, "test@example.com", "Subject", "Body", Priority.HIGH, Channel.EMAIL, Status.PROCESSING, meta, 2, 5, 120, createdAt, updatedAt);
        
        assertThat(notif.getId()).isEqualTo(id);
        assertThat(notif.getStatus()).isEqualTo(Status.PROCESSING);
        assertThat(notif.getMaxRetries()).isEqualTo(5); // Passed maxRetries should override metadata
        assertThat(notif.getRetryDelay()).isEqualTo(120);
        assertThat(notif.getCreatedAt()).isEqualTo(createdAt);
        assertThat(notif.getUpdatedAt()).isEqualTo(updatedAt);
        assertThat(notif.getCurrentAttempts()).isEqualTo(2);
    }
    
    @Test
    void testUpdateStatus() {
        Notification notif = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        notif.updateStatus(Status.PROCESSING);
        assertThat(notif.getStatus()).isEqualTo(Status.PROCESSING);
        
        // test attempts
        notif.incrementAttempts();
        assertThat(notif.getCurrentAttempts()).isEqualTo(1);
    }
}
