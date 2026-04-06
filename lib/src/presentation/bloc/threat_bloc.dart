import 'package:equatable/equatable.dart';
import 'package:flutter_bloc/flutter_bloc.dart';

import '../../core/platform/threat_platform_api.dart';
import '../../domain/entities/app_settings.dart';

part 'threat_event.dart';
part 'threat_state.dart';

class ThreatBloc extends Bloc<ThreatEvent, ThreatState> {
  ThreatBloc({required ThreatPlatformApi platformApi})
      : _platformApi = platformApi,
        super(const ThreatState.safe()) {
    on<ActivateThreatMode>(_onActivateThreatMode);
    on<DeactivateThreatMode>(_onDeactivateThreatMode);
    on<SyncThreatStatus>(_onSyncThreatStatus);
  }

  final ThreatPlatformApi _platformApi;

  Future<void> _onActivateThreatMode(
    ActivateThreatMode event,
    Emitter<ThreatState> emit,
  ) async {
    if (state.mode == ThreatMode.threat) {
      return;
    }

    try {
      await _platformApi.startThreatMode(settings: event.settings, beep: event.beep);
      emit(ThreatState.threat(beep: event.beep));
    } catch (_) {
      // Keep current state if platform call failed.
    }
  }

  Future<void> _onDeactivateThreatMode(
    DeactivateThreatMode event,
    Emitter<ThreatState> emit,
  ) async {
    if (state.mode == ThreatMode.safe) {
      return;
    }

    try {
      await _platformApi.stopThreatMode(settings: event.settings);
      emit(const ThreatState.safe());
    } catch (_) {
      // Keep current state if platform call failed.
    }
  }

  Future<void> _onSyncThreatStatus(
    SyncThreatStatus event,
    Emitter<ThreatState> emit,
  ) async {
    try {
      final status = await _platformApi.getThreatStatus();
      if (status.active) {
        emit(ThreatState.threat(beep: status.beep));
      } else {
        emit(const ThreatState.safe());
      }
    } catch (_) {
    }
  }
}
