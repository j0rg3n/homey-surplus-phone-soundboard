---
name: android-device-deploy
description: Install and relaunch the Android app on a physical device over (wireless) adb. Use when deploying, installing an APK, or when `adb install` seems to do nothing.
---

# Deploying to a physical Android device

`adb install` over wireless debugging silently fails with no useful error. Always use the two-step approach (build first with `./gradlew assembleDebug` in `android/`):

```
adb push android/app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/soundboard.apk
adb shell pm install -r /data/local/tmp/soundboard.apk
```

After install, force-stop and relaunch so the new code runs:

```
adb shell am force-stop com.soundboard
adb shell am start -n com.soundboard/.ui.MainActivity
```

- Wireless ADB drops when the screen locks. If the device vanishes from `adb devices`, run `adb connect <ip>:<port>` again.
- With several devices attached, pass `-s <serial-or-ip:port>` to every command.
- Don't commit or document real device IPs/ports/serials — use placeholders like `<ip>:<port>`.
