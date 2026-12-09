package com.pieceofsheit.watchremote.phone

import android.service.notification.NotificationListenerService

/**
 * Exists only to grant this app notification-listener access. MediaControllerHelper
 * asks MediaSessionManager for active sessions using this component.
 */
class MediaNotificationListenerService : NotificationListenerService()
