package app.lomwong;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Does nothing itself: while it is started, Android does not freeze the page in the background. */
public class Keep extends Service {
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }
}
