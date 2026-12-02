import re, sys
p = "android/app/src/main/AndroidManifest.xml"
s = open(p, encoding="utf-8").read()
perms = [
 '<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />',
 '<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />',
 '<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />',
 '<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />',
 '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />',
 '<uses-permission android:name="android.permission.WAKE_LOCK" />',
 '<uses-permission android:name="android.permission.VIBRATE" />',
]
add = "\n    ".join(x for x in perms if x.split('"')[1] not in s)
if add:
    s = s.replace("</manifest>", "    " + add + "\n</manifest>")
if "PlaybackService" not in s:
    svc = '<service android:name=".PlaybackService" android:exported="false" android:foregroundServiceType="mediaPlayback" />'
    s = s.replace("</application>", "    " + svc + "\n    </application>")
open(p, "w", encoding="utf-8").write(s)
print("manifest patched")
