package com.hub.notification.domain.exception;

public class InvalidRecipientFormatException extends InvalidNotificationException {
    public InvalidRecipientFormatException(String message) {
        super(message);
    }
}
