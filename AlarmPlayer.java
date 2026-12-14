package com.wakestop.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;

/** Loops the chosen sound on the alarm volume. Used by the test button and the trip service. */
final class AlarmPlayer {
    private static MediaPlayer player;

    static synchronized boolean play(Context context, String chosen) {
        stop();
        Uri[] options = {
            chosen == null ? null : Uri.parse(chosen),
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        };
        for (Uri uri : options) {
            if (uri == null) continue;
            try {
                player = new MediaPlayer();
                player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
                player.setDataSource(context, uri);
                player.setLooping(true);
                player.prepare();
                player.start();
                return true;
            } catch (Exception e) {
                stop();
            }
        }
        return false;
    }

    static synchronized void stop() {
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
