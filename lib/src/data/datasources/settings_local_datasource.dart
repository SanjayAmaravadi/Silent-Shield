import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

import '../../domain/entities/app_settings.dart';

class SettingsLocalDataSource {
  SettingsLocalDataSource(this._prefs);

  static const String _keySettingsJson = 'settings_json';

  final SharedPreferences _prefs;

  AppSettings readSettingsOrDefaults() {
    final String? raw = _prefs.getString(_keySettingsJson);
    if (raw == null || raw.isEmpty) {
      return AppSettings.defaults();
    }

    try {
      final Object? decoded = jsonDecode(raw);
      if (decoded is! Map<String, Object?>) {
        return AppSettings.defaults();
      }
      return _fromJson(decoded);
    } catch (_) {
      return AppSettings.defaults();
    }
  }

  Future<void> writeSettings(AppSettings settings) async {
    final String raw = jsonEncode(_toJson(settings));
    await _prefs.setString(_keySettingsJson, raw);
  }

  Map<String, Object?> _toJson(AppSettings s) {
    return <String, Object?>{
      'emergencyContacts': s.emergencyContacts,
      'policeStationNumber': s.policeStationNumber,
      'voicePhraseHelp': s.voicePhraseHelp,
      'voicePhraseHelpBeep': s.voicePhraseHelpBeep,
      'voicePhraseSafe': s.voicePhraseSafe,
      'shakeCount': s.shakeCount,
      'rotationThresholdDegrees': s.rotationThresholdDegrees,
      'cameraCaptureIntervalSeconds': s.cameraCaptureIntervalSeconds,
      'isSetupComplete': s.isSetupComplete,
    };
  }

  AppSettings _fromJson(Map<String, Object?> json) {
    final List<String> contacts = (json['emergencyContacts'] is List)
        ? (json['emergencyContacts'] as List)
            .whereType<String>()
            .map((String e) => e.trim())
            .where((String e) => e.isNotEmpty)
            .toList(growable: false)
        : const <String>[];

    final String police = (json['policeStationNumber'] as String?) ?? '';
    final String voiceHelp = (json['voicePhraseHelp'] as String?) ?? 'Help me';
    final String voiceHelpBeep =
        (json['voicePhraseHelpBeep'] as String?) ?? 'Help me beep';
    final String voiceSafe =
        (json['voicePhraseSafe'] as String?) ?? 'I am safe buddy';

    final int shakeCount = (json['shakeCount'] as num?)?.toInt() ?? 3;
    final int rotation =
        (json['rotationThresholdDegrees'] as num?)?.toInt() ?? 500;
    final int interval =
        (json['cameraCaptureIntervalSeconds'] as num?)?.toInt() ?? 10;
    final bool complete = (json['isSetupComplete'] as bool?) ?? false;

    return AppSettings(
      emergencyContacts: contacts,
      policeStationNumber: police,
      voicePhraseHelp: voiceHelp,
      voicePhraseHelpBeep: voiceHelpBeep,
      voicePhraseSafe: voiceSafe,
      shakeCount: shakeCount,
      rotationThresholdDegrees: rotation,
      cameraCaptureIntervalSeconds: interval,
      isSetupComplete: complete,
    );
  }
}
