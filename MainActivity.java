package com.wakestop.app;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(AlarmSoundPlugin.class);
        super.onCreate(savedInstanceState);
        wake(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        wake(intent);
    }

    /** Show over the lock screen only while an alarm is opening the app. */
    private void wake(Intent intent) {
        if (Build.VERSION.SDK_INT < 27 || intent == null) return;
        boolean alarm = intent.getBooleanExtra("alarm", false) && TripService.ringing;
        setShowWhenLocked(alarm);
        setTurnScreenOn(alarm);
    }
}
