package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import net.logstash.logback.argument.StructuredArguments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LogSenderAdapter implements ChannelSender {

    // Logger aislado configurado en logback-spring.xml con aditividad desactivada
    private static final Logger auditLog = LoggerFactory.getLogger("notification.dispatch.audit");

    @Override
    public boolean supports(Channel channel) {
        return channel == Channel.LOG;
    }

    @Override
    public void send(Notification notification) {
        // Registramos en JSON estructurado usando StructuredArguments de Logstash
        auditLog.info("Notification dispatch audit log",
                StructuredArguments.kv("uuid", notification.getId().toString()),
                StructuredArguments.kv("channel", Channel.LOG.name()),
                StructuredArguments.kv("status", notification.getStatus().name()),
                StructuredArguments.kv("recipient", notification.getRecipient()),
                StructuredArguments.kv("subject", notification.getSubject()),
                StructuredArguments.kv("body", notification.getBody()),
                StructuredArguments.kv("metadata", notification.getMetadata())
        );
    }
}
