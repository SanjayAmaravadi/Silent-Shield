import 'package:equatable/equatable.dart';
import 'package:flutter/services.dart';
import 'package:flutter_bloc/flutter_bloc.dart';

import '../../core/platform/threat_platform_api.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/repositories/settings_repository.dart';

part 'app_event.dart';
part 'app_state.dart';

class AppBloc extends Bloc<AppEvent, AppState> {
  AppBloc({
    required SettingsRepository settingsRepository,
    required ThreatPlatformApi threatPlatformApi,
  })  : _settingsRepository = settingsRepository,
        _threatPlatformApi = threatPlatformApi,
        super(const AppState.loading()) {
    on<AppStarted>(_onStarted);
    on<SetupCompleted>(_onSetupCompleted);
  }

  final SettingsRepository _settingsRepository;
  final ThreatPlatformApi _threatPlatformApi;

  Future<void> _onStarted(AppStarted event, Emitter<AppState> emit) async {
    emit(const AppState.loading());
    final AppSettings settings = await _settingsRepository.getSettings();
    if (!settings.isSetupComplete) {
      emit(AppState.needsSetup(settings));
    } else {
      emit(AppState.ready(settings));
      try {
        await _threatPlatformApi.syncThreatConfig(settings: settings);
      } on MissingPluginException {
      } on PlatformException {
      }
    }
  }

  Future<void> _onSetupCompleted(
    SetupCompleted event,
    Emitter<AppState> emit,
  ) async {
    final AppSettings complete = event.settings.copyWith(isSetupComplete: true);
    await _settingsRepository.saveSettings(complete);
    try {
      await _threatPlatformApi.syncThreatConfig(settings: complete);
    } on MissingPluginException {
      // Non-Android or tests without a platform channel.
    } on PlatformException {
      // Best-effort: Flutter state and SharedPreferences remain the source of truth in UI.
    }
    emit(AppState.ready(complete));
  }
}
