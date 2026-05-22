package com.hub.notification.application;

import com.hub.notification.domain.Notification;

public interface NotificationDispatcher {
    /**
     * Realiza el despacho físico de una notificación al canal correspondiente.
     *
     * @param notification la notificación a enviar
     */
    void dispatch(Notification notification);
}
