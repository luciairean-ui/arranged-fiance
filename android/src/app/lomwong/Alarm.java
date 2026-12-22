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
import android.os.Build;
import java.io.IOException;
import java.io.InputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Keeps the messages friends will send later and shows each one when its time comes, also after a restart. */
public class Alarm extends BroadcastReceiver {

    @Override public void onReceive(Context c, Intent i) { deliver(c); }

    static NotificationManager manager(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alarm", 0); }

    /** Replaces the whole list. Items: {at, ch, title, body, icon, hash, tag}. Due ones the old list still holds are shown first. */
    static synchronized void schedule(Context c, String list) {
        JSONArray left = deliver(c), all;
        try { all = new JSONArray(list); } catch (JSONException e) { return; }
        for (int i = 0; i < left.length(); i++) if (left.optJSONObject(i).optBoolean("test")) all.put(left.optJSONObject(i));
        save(c, all);
    }
    private static void save(Context c, JSONArray list) { prefs(c).edit().putString("list", list.toString()).commit(); arm(c); }

    static synchronized void test(Context c) {
        try {
            JSONArray all = list(c);
            all.put(new JSONObject().put("at", System.currentTimeMillis() + 10000).put("test", true).put("ch", "chat").put("title", "ล้อมวง")
                .put("body", "แจ้งเตือนใช้งานได้แล้ว").put("icon", "").put("hash", "").put("tag", "test"));
            save(c, all);
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static boolean exact(Context c) { return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms(); }

    private static synchronized JSONArray deliver(Context c) {
        long now = System.currentTimeMillis();
        JSONArray all = list(c), rest = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null) continue;
            if (o.optLong("at") > now) rest.put(o);
            else if (!MainActivity.visible) show(c, o.toString());
        }
        save(c, rest);
        return rest;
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
        if (next == Long.MAX_VALUE) am.cancel(p);
        else if (exact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, p);
    }

    static void clear(Context c) { manager(c).cancelAll(); }

    static void show(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            NotificationManager nm = manager(c);
            boolean chat = "chat".equals(o.optString("ch"));
            nm.createNotificationChannel(new NotificationChannel("chat", "แชต", NotificationManager.IMPORTANCE_HIGH));
            nm.createNotificationChannel(new NotificationChannel("post", "โพสต์และคอมเมนต์", NotificationManager.IMPORTANCE_DEFAULT));
            String tag = o.getString("tag"), hash = o.getString("hash"), body = o.getString("body");
            Intent open = new Intent(c, MainActivity.class).putExtra("hash", hash).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Notification.Builder b = new Notification.Builder(c, chat ? "chat" : "post").setSmallIcon(R.drawable.note).setColor(c.getColor(R.color.brand))
                .setContentTitle(o.getString("title")).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(chat ? Notification.CATEGORY_MESSAGE : Notification.CATEGORY_SOCIAL).setAutoCancel(true).setOnlyAlertOnce(true).setShowWhen(true)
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
