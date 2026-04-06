import 'package:equatable/equatable.dart';

class AppSettings extends Equatable {
  const AppSettings({
    required this.emergencyContacts,
    required this.policeStationNumber,
    required this.voicePhraseHelp,
    required this.voicePhraseHelpBeep,
    required this.voicePhraseSafe,
    required this.shakeCount,
    required this.rotationThresholdDegrees,
    required this.cameraCaptureIntervalSeconds,
    required this.isSetupComplete,
  });

  final List<String> emergencyContacts;
  final String policeStationNumber;
  final String voicePhraseHelp;
  final String voicePhraseHelpBeep;
  final String voicePhraseSafe;
  final int shakeCount;
  final int rotationThresholdDegrees;
  final int cameraCaptureIntervalSeconds;
  final bool isSetupComplete;

  AppSettings copyWith({
    List<String>? emergencyContacts,
    String? policeStationNumber,
    String? voicePhraseHelp,
    String? voicePhraseHelpBeep,
    String? voicePhraseSafe,
    int? shakeCount,
    int? rotationThresholdDegrees,
    int? cameraCaptureIntervalSeconds,
    bool? isSetupComplete,
  }) {
    return AppSettings(
      emergencyContacts: emergencyContacts ?? this.emergencyContacts,
      policeStationNumber: policeStationNumber ?? this.policeStationNumber,
      voicePhraseHelp: voicePhraseHelp ?? this.voicePhraseHelp,
      voicePhraseHelpBeep: voicePhraseHelpBeep ?? this.voicePhraseHelpBeep,
      voicePhraseSafe: voicePhraseSafe ?? this.voicePhraseSafe,
      shakeCount: shakeCount ?? this.shakeCount,
      rotationThresholdDegrees:
          rotationThresholdDegrees ?? this.rotationThresholdDegrees,
      cameraCaptureIntervalSeconds:
          cameraCaptureIntervalSeconds ?? this.cameraCaptureIntervalSeconds,
      isSetupComplete: isSetupComplete ?? this.isSetupComplete,
    );
  }

  factory AppSettings.defaults() {
    return const AppSettings(
      emergencyContacts: <String>[],
      policeStationNumber: '',
      voicePhraseHelp: 'Help me',
      voicePhraseHelpBeep: 'Help me beep',
      voicePhraseSafe: 'I am safe buddy',
      shakeCount: 3,
      rotationThresholdDegrees: 500,
      cameraCaptureIntervalSeconds: 10,
      isSetupComplete: false,
    );
  }

  @override
  List<Object?> get props => <Object?>[
        emergencyContacts,
        policeStationNumber,
        voicePhraseHelp,
        voicePhraseHelpBeep,
        voicePhraseSafe,
        shakeCount,
        rotationThresholdDegrees,
        cameraCaptureIntervalSeconds,
        isSetupComplete,
      ];
}
