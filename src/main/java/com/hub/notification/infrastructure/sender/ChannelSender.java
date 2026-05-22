package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;

public interface ChannelSender {
    boolean supports(Channel channel);
    void send(Notification notification);
}
