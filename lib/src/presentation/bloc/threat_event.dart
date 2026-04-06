part of 'threat_bloc.dart';

sealed class ThreatEvent extends Equatable {
  const ThreatEvent();

  @override
  List<Object?> get props => const <Object?>[];
}

class ActivateThreatMode extends ThreatEvent {
  const ActivateThreatMode({required this.settings, required this.beep});

  final AppSettings settings;
  final bool beep;

  @override
  List<Object?> get props => <Object?>[settings, beep];
}

class DeactivateThreatMode extends ThreatEvent {
  const DeactivateThreatMode({required this.settings});

  final AppSettings settings;

  @override
  List<Object?> get props => <Object?>[settings];
}

class SyncThreatStatus extends ThreatEvent {
  const SyncThreatStatus();
}
