package app.lomwong;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.IOException;
import java.io.InputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Keeps the messages friends will send later and shows each one when its time comes, also after a restart. */
public class Alarm extends BroadcastReceiver {
    private static final String CHANNEL = "chat";

    @Override public void onReceive(Context c, Intent i) { deliver(c); }

    static NotificationManager manager(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alarm", 0); }

    /** Replaces the whole list. Items: {at, title, body, icon, hash, tag}. */
    static synchronized void schedule(Context c, String list) { prefs(c).edit().putString("list", list).commit(); arm(c); }

    private static synchronized void deliver(Context c) {
        long now = System.currentTimeMillis();
        JSONArray all = list(c), rest = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null) continue;
            if (o.optLong("at") > now) rest.put(o);
            else if (!MainActivity.visible) show(c, o.toString());
        }
        prefs(c).edit().putString("list", rest.toString()).commit();
        arm(c);
    }

    private static JSONArray list(Context c) {
        try { return new JSONArray(prefs(c).getString("list", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    private static void arm(Context c) {
        long next = Long.MAX_VALUE;
        JSONArray all = list(c);
        for (int i = 0; i < all.length(); i++) { JSONObject o = all.optJSONObject(i); if (o != null) next = Math.min(next, o.optLong("at", Long.MAX_VALUE)); }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, Alarm.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (next == Long.MAX_VALUE) am.cancel(p); else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
    }

    static void clear(Context c) { manager(c).cancelAll(); }

    static void show(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            NotificationManager nm = manager(c);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "แชต", NotificationManager.IMPORTANCE_HIGH));
            String tag = o.getString("tag"), hash = o.getString("hash"), body = o.getString("body");
            Intent open = new Intent(c, MainActivity.class).putExtra("hash", hash).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Notification.Builder b = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.note).setColor(c.getColor(R.color.brand))
                .setContentTitle(o.getString("title")).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_MESSAGE).setAutoCancel(true).setOnlyAlertOnce(true).setShowWhen(true)
                .setWhen(o.optLong("at", System.currentTimeMillis()))
                .setContentIntent(PendingIntent.getActivity(c, hash.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            Bitmap face = face(c, o.optString("icon"));
            if (face != null) b.setLargeIcon(face);
            nm.notify(tag, 1, b.build());
        } catch (JSONException e) { /* malformed note: nothing to show */ }
    }

    private static Bitmap face(Context c, String icon) {
        if (icon.isEmpty()) return null;
        try (InputStream in = c.getAssets().open("www/social/" + icon)) { return BitmapFactory.decodeStream(in); } catch (IOException e) { return null; }
    }
}
