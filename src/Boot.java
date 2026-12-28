package org.example.gs8.audiofix;
import android.content.*;
public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) &&
           c.getSharedPreferences("cfg4",0).getBoolean("boot",false))
            try{c.startForegroundService(new Intent(c,Monitor.class));}catch(RuntimeException denied){/* Политика ГУ. Нет повторных запусков. */}
    }
}