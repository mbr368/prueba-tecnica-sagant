package com.hub.notification.infrastructure.sender;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import net.logstash.logback.argument.StructuredArguments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Dispatches notifications via the LOG channel.
 *
 * Per NFR-03 (Flujo B), the audit logger emits THREE structured JSON events per dispatch:
 *   1. PROCESSING – sent before physical dispatch begins
 *   2. SENT        – sent on successful completion
 *   3. FAILED      – sent when the dispatch fails
 *
 * The RECEIVED event is recorded at ingestion time by the IngressNotificationUseCase
 * so that it captures the moment the notification entered the system, not the dispatch moment.
 *
 * Additivity is disabled in logback-spring.xml ("notification.dispatch.audit" logger),
 * ensuring audit payloads never spill into the infrastructure log (Flow A).
 */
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
        // Evento 1: PROCESSING — inicio del intento de despacho físico
        auditLog.info("Notification dispatch audit log",
                StructuredArguments.kv("uuid", notification.getId().toString()),
                StructuredArguments.kv("channel", Channel.LOG.name()),
                StructuredArguments.kv("lifecycleEvent", "PROCESSING"),
                StructuredArguments.kv("recipient", notification.getRecipient()),
                StructuredArguments.kv("subject", notification.getSubject()),
                StructuredArguments.kv("body", notification.getBody()),
                StructuredArguments.kv("metadata", notification.getMetadata())
        );

        try {
            // El canal LOG no tiene un sistema externo real: el despacho es el propio log de auditoría.
            // Evento 2: SENT — despacho exitoso
            auditLog.info("Notification dispatch audit log",
                    StructuredArguments.kv("uuid", notification.getId().toString()),
                    StructuredArguments.kv("channel", Channel.LOG.name()),
                    StructuredArguments.kv("lifecycleEvent", "SENT"),
                    StructuredArguments.kv("recipient", notification.getRecipient()),
                    StructuredArguments.kv("subject", notification.getSubject()),
                    StructuredArguments.kv("body", notification.getBody()),
                    StructuredArguments.kv("metadata", notification.getMetadata())
            );
        } catch (Exception e) {
            // Evento 2 alternativo: FAILED
            auditLog.error("Notification dispatch audit log",
                    StructuredArguments.kv("uuid", notification.getId().toString()),
                    StructuredArguments.kv("channel", Channel.LOG.name()),
                    StructuredArguments.kv("lifecycleEvent", "FAILED"),
                    StructuredArguments.kv("recipient", notification.getRecipient()),
                    StructuredArguments.kv("subject", notification.getSubject()),
                    StructuredArguments.kv("body", notification.getBody()),
                    StructuredArguments.kv("metadata", notification.getMetadata()),
                    StructuredArguments.kv("errorInfo", e.getMessage())
            );
            throw e;
        }
    }

    /**
     * Registra el evento RECEIVED en el audit log cuando la notificación entra al sistema.
     * Debe ser invocado desde la capa de ingesta (IngressNotificationUseCase) para el canal LOG.
     */
    public static void auditReceived(Notification notification) {
        Logger auditLogger = LoggerFactory.getLogger("notification.dispatch.audit");
        auditLogger.info("Notification dispatch audit log",
                StructuredArguments.kv("uuid", notification.getId().toString()),
                StructuredArguments.kv("channel", Channel.LOG.name()),
                StructuredArguments.kv("lifecycleEvent", "RECEIVED"),
                StructuredArguments.kv("recipient", notification.getRecipient()),
                StructuredArguments.kv("subject", notification.getSubject()),
                StructuredArguments.kv("body", notification.getBody()),
                StructuredArguments.kv("metadata", notification.getMetadata())
        );
    }
}
