package com.wakestop.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.PermissionState;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import android.content.Intent;
import android.database.Cursor;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "AlarmSound", permissions = {
    @Permission(alias = "notify", strings = {"android.permission.POST_NOTIFICATIONS"})
})
public class AlarmSoundPlugin extends Plugin {
    @PluginMethod
    public void pickTone(PluginCall call) {
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM | RingtoneManager.TYPE_RINGTONE);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        String current = call.getString("uri");
        if (current != null) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current));
        startActivityForResult(call, i, "toneResult");
    }

    @PluginMethod
    public void pickFile(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(call, i, "fileResult");
    }

    @ActivityCallback
    private void toneResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject out = new JSObject();
        Intent data = result.getData();
        if (result.getResultCode() == Activity.RESULT_OK && data != null) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (uri != null) {
                Ringtone tone = RingtoneManager.getRingtone(getContext(), uri);
                out.put("uri", uri.toString());
                if (tone != null) out.put("name", tone.getTitle(getContext()));
            }
        }
        call.resolve(out);
    }

    @ActivityCallback
    private void fileResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject out = new JSObject();
        Intent data = result.getData();
        if (result.getResultCode() == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                // keep access to the file after the app restarts
                getContext().getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) { }
            out.put("uri", uri.toString());
            try (Cursor c = getContext().getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) out.put("name", c.getString(0));
            } catch (Exception ignored) { }
        }
        call.resolve(out);
    }

    @PluginMethod
    public void play(PluginCall call) {
        if (AlarmPlayer.play(getContext(), call.getString("uri"))) call.resolve();
        else call.reject("No playable sound");
    }

    @PluginMethod
    public void stop(PluginCall call) {
        AlarmPlayer.stop();
        call.resolve();
    }

    @PluginMethod
    public void startTrip(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notify") != PermissionState.GRANTED) {
            requestPermissionForAlias("notify", call, "notifyResult");
        } else {
            begin(call);
        }
    }

    @PermissionCallback
    private void notifyResult(PluginCall call) {
        begin(call);
    }

    private void begin(PluginCall call) {
        Context c = getContext();
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            call.reject("Allow precise location access for this app");
            return;
        }
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            call.reject("Turn on GPS first");
            return;
        }
        JSArray route = call.getArray("route", new JSArray());
        c.getSharedPreferences(TripService.PREFS, Context.MODE_PRIVATE).edit()
            .clear()
            .putBoolean("active", true)
            .putString("lat", String.valueOf(call.getDouble("lat")))
            .putString("lng", String.valueOf(call.getDouble("lng")))
            .putInt("radius", call.getInt("radius", 1500))
            .putString("sound", call.getString("uri"))
            .putString("route", route.toString())
            .commit();
        AlarmPlayer.stop();
        TripService.active = true;
        TripService.remaining = -1;
        TripService.ringing = false;
        TripService.stage = 0;
        ContextCompat.startForegroundService(c, new Intent(c, TripService.class));
        askBattery(c);
        call.resolve();
    }

    /** Some phones kill background apps unless battery optimisation is off. */
    private void askBattery(Context c) {
        if (Build.VERSION.SDK_INT < 23) return;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm.isIgnoringBatteryOptimizations(c.getPackageName())) return;
        try {
            getActivity().startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + c.getPackageName())));
        } catch (Exception ignored) { }
    }

    @PluginMethod
    public void stopTrip(PluginCall call) {
        Context c = getContext();
        c.getSharedPreferences(TripService.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        c.stopService(new Intent(c, TripService.class));
        TripService.active = false;
        TripService.ringing = false;
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject out = new JSObject();
        out.put("active", TripService.active);
        out.put("ringing", TripService.ringing);
        out.put("offRoute", TripService.offRoute);
        out.put("stage", TripService.stage);
        out.put("remaining", TripService.remaining);
        out.put("lat", TripService.lat);
        out.put("lng", TripService.lng);
        call.resolve(out);
    }

    @Override
    protected void handleOnDestroy() {
        if (!TripService.ringing) AlarmPlayer.stop();
    }
}
