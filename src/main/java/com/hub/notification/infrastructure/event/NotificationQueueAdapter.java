package com.hub.notification.infrastructure.event;

import com.hub.notification.application.NotificationQueuePort;
import com.hub.notification.domain.Notification;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import java.util.concurrent.Executor;

@Component
public class NotificationQueueAdapter implements NotificationQueuePort {

    private final Executor notificationTaskExecutor;
    private final AsyncNotificationDispatcher asyncNotificationDispatcher;

    public NotificationQueueAdapter(@Qualifier("notificationTaskExecutor") Executor notificationTaskExecutor,
                                    AsyncNotificationDispatcher asyncNotificationDispatcher) {
        this.notificationTaskExecutor = notificationTaskExecutor;
        this.asyncNotificationDispatcher = asyncNotificationDispatcher;
    }

    @Override
    public void enqueue(Notification notification) {
        Runnable dispatchTask = () -> asyncNotificationDispatcher.dispatch(notification);
        PriorityTask priorityTask = new PriorityTask(notification, dispatchTask);
        notificationTaskExecutor.execute(priorityTask);
    }
}
