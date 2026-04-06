part of 'threat_bloc.dart';

enum ThreatMode { safe, threat }

class ThreatState extends Equatable {
  const ThreatState._({required this.mode, required this.beep});

  const ThreatState.safe() : this._(mode: ThreatMode.safe, beep: false);

  const ThreatState.threat({required bool beep})
      : this._(mode: ThreatMode.threat, beep: beep);

  final ThreatMode mode;
  final bool beep;

  @override
  List<Object?> get props => <Object?>[mode, beep];
}
