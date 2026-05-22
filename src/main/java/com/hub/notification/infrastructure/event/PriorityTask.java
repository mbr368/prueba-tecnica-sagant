package com.hub.notification.infrastructure.event;

import com.hub.notification.domain.Notification;

public class PriorityTask implements Runnable, Comparable<PriorityTask> {

    private final Notification notification;
    private final Runnable task;

    public PriorityTask(Notification notification, Runnable task) {
        this.notification = notification;
        this.task = task;
    }

    public Notification getNotification() {
        return notification;
    }

    @Override
    public void run() {
        if (task != null) {
            task.run();
        }
    }

    public int getWeight() {
        if (notification == null || notification.getPriority() == null) {
            return 1;
        }
        switch (notification.getPriority()) {
            case HIGH:
                return 3;
            case MEDIUM:
                return 2;
            case LOW:
            default:
                return 1;
        }
    }

    @Override
    public int compareTo(PriorityTask other) {
        return Integer.compare(other.getWeight(), this.getWeight());
    }
}
