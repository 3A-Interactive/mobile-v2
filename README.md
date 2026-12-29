# Gyroslash: phone app

**Turns an Android phone into the sword for [Gyroslash](https://github.com/3A-Interactive/Gyroslash).**

[Türkçe](README.tr.md) · [Download](https://github.com/3A-Interactive/mobile-v2/releases/latest) · [The game](https://github.com/3A-Interactive/Gyroslash)

[![A perfect parry in the game](https://raw.githubusercontent.com/3A-Interactive/Gyroslash/main/docs/images/perfect-parry.jpg)](https://github.com/3A-Interactive/Gyroslash)

The app streams the phone's motion sensors to the PC over the local network. The game turns them into sword movement and
sends vibration back when blades meet. The app's text is in Turkish.

## Features

- **No IP address to type.** The app finds the PC by broadcasting on the local network.
- **About 100 samples per second** of orientation, angular velocity and acceleration, read on a dedicated thread so
  drawing the screen never delays them.
- **Vibration designed on the PC.** The game sends patterns, so its feel can change without an app update.
- **A joystick under the thumb** for walking, on the left or right to match the sword hand set in the game.
- **Low-latency Wi-Fi lock** during play, so power saving does not hold back vibration.

## Use

1. Install the APK from [Releases](https://github.com/3A-Interactive/mobile-v2/releases/latest) on Android 8.0 or newer.
2. Put the phone and PC on the same Wi-Fi or phone hotspot.
3. Press **Kalibrasyon** (Calibration) in the game.
4. Point the phone forward like a sword, screen facing you, and press **Kalibrasyon** in the app.

Press **YENİDEN ORTALA** (Re-centre) whenever the sword stops lining up with your hand.

## Build from source

You need JDK 17 or newer and the Android SDK (API 37), or a current version of Android Studio.

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug      # install on a connected phone
```

To test the app without the game, run `python tools/udp_listener.py` on the PC. It accepts the phone and prints how many
sensor packets arrive each second.

## Code

Native Kotlin and Jetpack Compose, in `app/src/main/java/com/gyroslash/mobile`:

| Path | Role |
|---|---|
| `MainActivity.kt` | Calibration and game screens |
| `ThumbStick.kt` | The joystick |
| `net/PhoneConnection.kt` | Finding the PC, sending samples, receiving messages |
| `sensor/` | Reading sensors behind the `SensorSource` interface, plus a mock source |
| `haptics/PhoneVibrator.kt` | Playing vibration patterns |

The messages are documented in the game repository: [Protocol](https://github.com/3A-Interactive/Gyroslash/blob/main/docs/PROTOCOL.md).

## Team

Made by **3A Interactive**. Connection and calibration by Enes ([@nagodyasene](https://github.com/nagodyasene)), sensor
streaming by Alkan ([@arukandesu](https://github.com/arukandesu)), automatic pairing, vibration and joystick by Yiğit Emre
([@yigitemrertn](https://github.com/yigitemrertn)). The full team is listed in the
[game repository](https://github.com/3A-Interactive/Gyroslash#team).

## License

[MIT License](LICENSE). The bundled Gradle wrapper is under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
