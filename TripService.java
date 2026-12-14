package com.wakestop.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import androidx.core.app.NotificationCompat;
import org.json.JSONArray;

/** Foreground service: follows GPS and rings the alarm, also while the screen is off. */
public class TripService extends Service implements LocationListener {
    static final String PREFS = "wakestop_trip";
    static final String ACTION_STOP = "com.wakestop.app.STOP";
    private static final int ID_TRIP = 1, ID_WARN = 2;

    // read by the app screen through AlarmSoundPlugin.status()
    static volatile boolean active, ringing, offRoute;
    static volatile int stage;
    static volatile double remaining = -1, lat, lng;

    private LocationManager locations;
    private PowerManager.WakeLock wakeLock;
    private double[][] route = new double[0][];
    private double[] rest = new double[0];
    private double destLat, destLng, radius;
    private String sound;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finishTrip();
            return START_NOT_STICKY;
        }
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (!p.getBoolean("active", false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            createChannels();
            Notification n = tripNotification("Finding GPS…");
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID_TRIP, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(ID_TRIP, n);
            load(p);
            listen();
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void load(SharedPreferences p) throws Exception {
        destLat = Double.parseDouble(p.getString("lat", "0"));
        destLng = Double.parseDouble(p.getString("lng", "0"));
        radius = p.getInt("radius", 1500);
        sound = p.getString("sound", null);
        JSONArray a = new JSONArray(p.getString("route", "[]"));
        route = new double[a.length()][];
        rest = new double[a.length()];
        for (int i = 0; i < a.length(); i++) {
            JSONArray q = a.getJSONArray(i);
            route[i] = new double[]{q.getDouble(0), q.getDouble(1)};
        }
        for (int i = a.length() - 2; i >= 0; i--) {
            rest[i] = rest[i + 1] + distance(route[i][0], route[i][1], route[i + 1][0], route[i + 1][1]);
        }
        active = true;
        ringing = false;
        offRoute = false;
        stage = p.getInt("stage", 0);
        remaining = -1;
    }

    private void listen() throws SecurityException {
        if (wakeLock == null) {
            wakeLock = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wakestop:trip");
            wakeLock.acquire(12 * 60 * 60 * 1000L);
        }
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        locations.removeUpdates(this);
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            if (locations.getAllProviders().contains(provider)) {
                locations.requestLocationUpdates(provider, 3000, 0, this, Looper.getMainLooper());
            }
        }
    }

    @Override
    public void onLocationChanged(Location l) {
        if (!active || ringing || l.getAccuracy() > 300) return;
        lat = l.getLatitude();
        lng = l.getLongitude();
        remaining = remainingAlongRoute(lat, lng, l.getAccuracy());
        double speed = l.hasSpeed() ? l.getSpeed() : 0;
        double trigger = Math.max(radius, speed * 120);
        if (remaining < trigger) {
            ring();
            return;
        }
        if (remaining < trigger * 2.2 && stage < 1) warn();
        String text = format(remaining) + (offRoute ? " (straight line, off route)" : " left");
        manager().notify(ID_TRIP, tripNotification(text));
    }

    /** Distance still to travel on the chosen route; straight line if we are not on it. */
    private double remainingAlongRoute(double y, double x, float accuracy) {
        double straight = distance(y, x, destLat, destLng);
        if (route.length < 2) {
            offRoute = false;
            return straight;
        }
        double kx = 111320 * Math.cos(Math.toRadians(y)), ky = 110540;
        double best = Double.MAX_VALUE, result = straight;
        for (int i = 0; i < route.length - 1; i++) {
            double ax = (route[i][1] - x) * kx, ay = (route[i][0] - y) * ky;
            double dx = (route[i + 1][1] - route[i][1]) * kx, dy = (route[i + 1][0] - route[i][0]) * ky;
            double len = dx * dx + dy * dy;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len));
            double d = Math.hypot(ax + t * dx, ay + t * dy);
            if (d < best) {
                best = d;
                result = (1 - t) * Math.sqrt(len) + rest[i + 1];
            }
        }
        double[] end = route[route.length - 1];
        offRoute = best > Math.max(500, accuracy);
        return offRoute ? straight : result + distance(end[0], end[1], destLat, destLng);
    }

    private void warn() {
        stage = 1;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("stage", 1).apply();
        manager().notify(ID_WARN, new NotificationCompat.Builder(this, "warn")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Getting close to your stop")
            .setContentText("Be ready. " + format(remaining) + " left")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(open(false))
            .build());
    }

    private void ring() {
        stage = 2;
        ringing = true;
        if (locations != null) locations.removeUpdates(this);
        AlarmPlayer.play(this, sound);
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        long[] pattern = {0, 600, 300};
        AudioAttributes alarmUse = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, 0), alarmUse);
        else v.vibrate(pattern, 0, alarmUse);
        manager().cancel(ID_WARN);
        manager().notify(ID_TRIP, new NotificationCompat.Builder(this, "alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Your stop is near!")
            .setContentText("Get ready to get off")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open(true))
            .setFullScreenIntent(open(true), true)
            .addAction(0, "STOP", stopIntent())
            .build());
    }

    private void finishTrip() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear().apply();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        active = false;
        ringing = false;
        if (locations != null) locations.removeUpdates(this);
        AlarmPlayer.stop();
        ((Vibrator) getSystemService(VIBRATOR_SERVICE)).cancel();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        manager().cancel(ID_TRIP);
        manager().cancel(ID_WARN);
        super.onDestroy();
    }

    private NotificationManager manager() {
        return (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT < 26) return;
        manager().createNotificationChannel(new NotificationChannel("trip", "Trip progress", NotificationManager.IMPORTANCE_LOW));
        manager().createNotificationChannel(new NotificationChannel("warn", "Early warning", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel alarm = new NotificationChannel("alarm", "Stop alarm", NotificationManager.IMPORTANCE_HIGH);
        alarm.setSound(null, null); // AlarmPlayer makes the sound
        manager().createNotificationChannel(alarm);
    }

    private PendingIntent open(boolean alarm) {
        Intent i = new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("alarm", alarm);
        return PendingIntent.getActivity(this, alarm ? 1 : 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent stopIntent() {
        Intent i = new Intent(this, TripService.class).setAction(ACTION_STOP);
        return PendingIntent.getService(this, 2, i, PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification tripNotification(String text) {
        return new NotificationCompat.Builder(this, "trip")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("WakeStop is watching your trip")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(false))
            .addAction(0, "Stop trip", stopIntent())
            .build();
    }

    private static double distance(double a, double b, double c, double d) {
        float[] out = new float[1];
        Location.distanceBetween(a, b, c, d, out);
        return out[0];
    }

    private static String format(double m) {
        return m >= 1000 ? String.format(java.util.Locale.US, "%.1f km", m / 1000) : Math.round(m) + " m";
    }

    // required on older Android versions
    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }
}
