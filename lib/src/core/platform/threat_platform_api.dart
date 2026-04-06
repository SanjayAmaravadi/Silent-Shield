import 'package:flutter/services.dart';

import '../../domain/entities/app_settings.dart';

class ThreatPlatformApi {
  ThreatPlatformApi({MethodChannel? channel})
      : _channel = channel ?? const MethodChannel(_channelName);

  static const String _channelName = 'com.womensafety.smartthreat/threat';

  final MethodChannel _channel;

  Future<void> startThreatMode({required AppSettings settings, required bool beep}) {
    return _channel.invokeMethod<void>('startThreatMode', <String, Object?>{
      'emergencyContacts': settings.emergencyContacts,
      'policeStationNumber': settings.policeStationNumber,
      'cameraCaptureIntervalSeconds': settings.cameraCaptureIntervalSeconds,
      'beep': beep,
    });
  }

  Future<void> stopThreatMode({required AppSettings settings}) {
    return _channel.invokeMethod<void>('stopThreatMode', <String, Object?>{
      'emergencyContacts': settings.emergencyContacts,
      'policeStationNumber': settings.policeStationNumber,
    });
  }

  Future<void> startDetection({required AppSettings settings}) {
    return _channel.invokeMethod<void>('startDetection', <String, Object?>{
      'emergencyContacts': settings.emergencyContacts,
      'policeStationNumber': settings.policeStationNumber,
      'shakeCount': settings.shakeCount,
      'rotationThresholdDegrees': settings.rotationThresholdDegrees,
      'cameraCaptureIntervalSeconds': settings.cameraCaptureIntervalSeconds,
    });
  }

  /// Writes contacts, police, intervals, and motion thresholds to native [threat_config].
  /// Restarts the detection foreground service when motion monitoring is enabled so
  /// running services pick up new values without relying only on Flutter rebuilds.
  Future<void> syncThreatConfig({required AppSettings settings}) {
    return _channel.invokeMethod<void>('syncThreatConfig', <String, Object?>{
      'emergencyContacts': settings.emergencyContacts,
      'policeStationNumber': settings.policeStationNumber,
      'shakeCount': settings.shakeCount,
      'rotationThresholdDegrees': settings.rotationThresholdDegrees,
      'cameraCaptureIntervalSeconds': settings.cameraCaptureIntervalSeconds,
    });
  }

  Future<void> stopDetection() {
    return _channel.invokeMethod<void>('stopDetection');
  }

  /// From [MainActivity]: prompts SIM choice when multiple subscriptions and none stored.
  /// Returns map keys: `prompted`, `needsSelection`, `subscriptionCount`, optional `error`.
  /// Runs one full evidence cycle (video + stills) via [ThreatForegroundService] for debugging.
  Future<void> debugEvidenceCaptureOnce({int durationSeconds = 10}) {
    return _channel.invokeMethod<void>(
      'debugEvidenceCaptureOnce',
      <String, Object?>{'durationSeconds': durationSeconds},
    );
  }

  Future<Map<String, Object?>> checkAndPromptSimSelection() async {
    final Object? raw =
        await _channel.invokeMethod<Object?>('checkAndPromptSimSelection');
    if (raw is Map) {
      return raw.map((Object? k, Object? v) => MapEntry(k.toString(), v));
    }
    return <String, Object?>{};
  }

  Future<void> requestIgnoreBatteryOptimizations() {
    return _channel.invokeMethod<void>('requestIgnoreBatteryOptimizations');
  }

  Future<bool> isIgnoringBatteryOptimizations() async {
    final bool? ignoring =
        await _channel.invokeMethod<bool>('isIgnoringBatteryOptimizations');
    return ignoring ?? false;
  }

  Future<bool> isDeviceAdminActive() async {
    final bool? active =
        await _channel.invokeMethod<bool>('isDeviceAdminActive');
    return active ?? false;
  }

  Future<void> requestDeviceAdmin() {
    return _channel.invokeMethod<void>('requestDeviceAdmin');
  }

  Future<({bool active, bool beep})> getThreatStatus() async {
    final Map<Object?, Object?>? raw =
        await _channel.invokeMethod<Map<Object?, Object?>>('getThreatStatus');
    final bool active = raw?['active'] == true;
    final bool beep = raw?['beep'] == true;
    return (active: active, beep: beep);
  }
}
