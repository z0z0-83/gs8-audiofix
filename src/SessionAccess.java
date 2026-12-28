package org.example.gs8.audiofix;

import android.service.notification.NotificationListenerService;

// Не запрашиваем список уведомлений, не разбираем и не сохраняем их содержимое.
// Android 9 разрешает MediaSessionManager работу с чужими сессиями через активный listener.
public final class SessionAccess extends NotificationListenerService {
    static volatile boolean ready;
    static volatile Runnable changed;
    private static void signal(boolean connected){
        ready=connected;
        Runnable notify=changed;
        if(notify!=null)notify.run();
    }
    @Override public void onListenerConnected(){signal(true);}
    @Override public void onListenerDisconnected(){signal(false);}
    @Override public void onDestroy(){signal(false);super.onDestroy();}
}
