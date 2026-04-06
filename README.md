# Smart Threat Detection and Emergency Protection System for Women

A production-ready Android application built with Flutter and Kotlin that provides real-time threat detection, emergency alerts, and evidence capture to enhance personal safety.

---

## 📱 Features

- **Manual Threat Activation**
  - Two distinct activation buttons: **Threat Mode** and **Threat + Beep**
  - Deliberate deactivation flow with confirmation screen

- **Automatic Detection**
  - **Motion Detection**: Triggers on shake (configurable count) and rotation (degrees)
  - Works in background and on lock screen (no continuous microphone listening)

- **Emergency Alerts**
  - Sends SMS alerts to emergency contacts and police number
  - Includes Google Maps link with current GPS location
  - **Sends exactly 3 messages**, 30 seconds apart, on first threat entry
  - Cancels pending messages on deactivation

- **Evidence Capture**
  - Periodic camera capture (front/back) with GPS EXIF tagging
  - Configurable capture interval

- **Beep Alarm**
  - High-volume alarm in “Threat + Beep” mode
  - Auto-asserts max volume and audio focus

- **Permissions & Battery**
  - Runtime permission education screen
  - Battery optimization ignore request
  - Device admin support for tamper resistance

- **Boot Persistence**
  - Motion and voice services auto-restart after reboot if enabled

- **Settings**
  - Editable settings from Home screen (gear icon)
  - Contacts, police number, voice phrases, sensor thresholds

---

## 🏗️ Architecture

### Clean Architecture (Flutter + Kotlin)

```
├─ lib/
│  ├─ src/
│  │  ├─ core/
│  │  │  └─ platform/          # MethodChannel bridge to Android
│  │  ├─ domain/
│  │  │  ├─ entities/           # AppSettings
│  │  │  └─ repositories/       # Abstract contracts
│  │  ├─ data/
│  │  │  ├─ datasources/        # SharedPreferences
│  │  │  └─ repositories/       # Repository implementations
│  │  ├─ presentation/
│  │  │  ├─ bloc/               # BLoC state management
│  │  │  ├─ screens/            # UI screens
│  │  │  └─ widgets/            # Reusable widgets
│  │  └─ di/                    # Dependency injection (GetIt)
└─ android/
   └─ app/src/main/kotlin/...   # Native services & platform channel
```

### State Management
- **BLoC** pattern for UI state
- **SharedPreferences** for persisted configuration
- **Foreground Services** for background detection

### Native Android Services
- `ThreatForegroundService`: Core threat logic, SMS, beep, evidence capture
- `DetectionForegroundService`: Motion detection (accelerometer + gyroscope); auto-trigger uses threat without alarm (alarm only via explicit **THREAT + BEEP**)
- `BootReceiver`: Restarts detection after reboot when enabled

---

## 🛠️ Tech Stack

### Flutter (Dart)
- Flutter 3.x with null safety
- `flutter_bloc`: State management
- `equatable`: Value equality
- `get_it`: Dependency injection
- `shared_preferences`: Local persistence
- `permission_handler`: Runtime permissions

### Android (Kotlin)
- Minimum SDK: 24
- Target SDK: 34
- `androidx.lifecycle:lifecycle-service`
- `play-services-location`: GPS location
- `CameraX`: Camera capture
- `androidx.exifinterface`: GPS EXIF tagging

---

## 📦 Package Structure

### Flutter Packages
```yaml
dependencies:
  flutter:
    sdk: flutter
  flutter_bloc: ^8.1.6
  equatable: ^2.0.5
  get_it: ^7.7.0
  shared_preferences: ^2.3.2
  permission_handler: ^11.3.1
```

### Android Dependencies
```kotlin
dependencies {
    implementation("androidx.lifecycle:lifecycle-service:2.7.0")
    implementation("com.google.android.gms:play-services-location:21.2.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // CameraX core, camera2, lifecycle, view
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
}
```

---

## 🧩 Data Models

### AppSettings (Dart)
```dart
class AppSettings {
  final List<String> emergencyContacts;
  final String policeStationNumber;
  final String voicePhraseHelp;
  final String voicePhraseHelpBeep;
  final String voicePhraseSafe;
  final int shakeCount;
  final int rotationThresholdDegrees;
  final int cameraCaptureIntervalSeconds;
  final bool isSetupComplete;
}
```

### Native SharedPreferences Keys
- `emergency_contacts` (StringSet)
- `police_number` (String)
- `voice_phrase_help` (String)
- `voice_phrase_help_beep` (String)
- `voice_phrase_safe` (String)
- `shake_count` (Int)
- `rotation_threshold_degrees` (Int)
- `camera_interval_seconds` (Int)
- `detection_enabled` (Boolean)
- `threat_active` (Boolean)
- `threat_beep` (Boolean)

---

## 🔧 Setup & Installation

### Prerequisites
- Flutter SDK 3.x
- Android Studio with SDK 34
- A physical Android device (recommended for testing)

### Clone & Bootstrap
```bash
git clone <repo-url>
cd smart_threat_detection
flutter pub get
```

### Build & Run
```bash
# Debug APK
flutter build apk --debug

# Run on device/emulator
flutter run
```

### Android Build (Native)
```bash
cd android
./gradlew :app:assembleDebug
```

---

## 📋 Permissions Required

| Permission | Purpose |
|-----------|---------|
| `ACCESS_FINE_LOCATION` | GPS location for SMS alerts |
| `SEND_SMS` | Send emergency SMS |
| `CAMERA` | Evidence capture |
| `FOREGROUND_SERVICE` | Background services |
| `WAKE_LOCK` | Keep CPU awake during threat |
| `RECEIVE_BOOT_COMPLETED` | Auto-restart after reboot |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Prevent background throttling |
| `BIND_DEVICE_ADMIN` | Tamper resistance |

---

## 🧪 Testing

### Unit/Widget Tests
```bash
flutter test
```

### Manual Validation Checklist
- **Setup flow**: Complete initial setup wizard
- **Permissions**: Grant all required permissions
- **Manual activation**: Tap Threat / Threat+Beep buttons
- **Motion activation**: Shake/rotate device to trigger (no alarm unless you use **THREAT + BEEP** manually)
- **SMS**: Verify 3 messages with 2-minute gaps
- **Deactivation**: UI flow
- **Settings**: Edit settings via gear icon
- **Boot persistence**: Reboot device; services restart

---

## 📦 APK Output

- **Debug APK**: `build/app/outputs/flutter-apk/app-debug.apk`
- **Release APK**: `build/app/outputs/flutter-apk/app-release.apk`

---

## 🤝 Contributing

1. Fork the repo
2. Create a feature branch
3. Commit changes with clear messages
4. Push and open a pull request

---

## 📄 License

This project is proprietary and not open source.

---

## 📞 Support

For issues or questions, contact the development team.

---

**Package ID**: `com.womensafety.smartthreat.smart_threat_detection`
