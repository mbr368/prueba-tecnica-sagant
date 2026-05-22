package com.hub.notification.domain.exception;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ExceptionsTest {

    @Test
    void testExceptions() {
        InvalidNotificationException e1 = new InvalidNotificationException("error");
        assertThat(e1.getMessage()).isEqualTo("error");

        InvalidNotificationMetadataException e2 = new InvalidNotificationMetadataException("error");
        assertThat(e2.getMessage()).isEqualTo("error");

        InvalidRecipientFormatException e3 = new InvalidRecipientFormatException("error");
        assertThat(e3.getMessage()).isEqualTo("error");

        NotificationNotFoundException e4 = new NotificationNotFoundException("error");
        assertThat(e4.getMessage()).isEqualTo("error");
    }
}
