p = 'android/app/src/main/AndroidManifest.xml'
s = open(p).read()
perms = ['ACCESS_COARSE_LOCATION', 'ACCESS_FINE_LOCATION', 'FOREGROUND_SERVICE',
         'FOREGROUND_SERVICE_LOCATION', 'POST_NOTIFICATIONS', 'WAKE_LOCK', 'VIBRATE',
         'USE_FULL_SCREEN_INTENT', 'REQUEST_IGNORE_BATTERY_OPTIMIZATIONS']
add = ''.join('    <uses-permission android:name="android.permission.%s" />\n' % n for n in perms)
service = '    <service android:name=".TripService" android:exported="false" android:foregroundServiceType="location" />\n    '
admob = '    <meta-data android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-2782532195607920~6588489761" />\n    '
s = s.replace('</application>', service + admob + '</application>', 1)
add += '    <uses-permission android:name="com.google.android.gms.permission.AD_ID" />\n'
s = s.replace('</manifest>', add + '</manifest>')
open(p, 'w').write(s)
