package com.hub.notification.application;

import com.hub.notification.domain.Notification;

public interface NotificationQueuePort {
    void enqueue(Notification notification);
}
