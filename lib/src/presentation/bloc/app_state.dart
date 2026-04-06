part of 'app_bloc.dart';

enum AppStatus { loading, needsSetup, ready }

class AppState extends Equatable {
  const AppState._({required this.status, this.settings});

  const AppState.loading() : this._(status: AppStatus.loading);

  const AppState.needsSetup(AppSettings settings)
      : this._(status: AppStatus.needsSetup, settings: settings);

  const AppState.ready(AppSettings settings)
      : this._(status: AppStatus.ready, settings: settings);

  final AppStatus status;
  final AppSettings? settings;

  @override
  List<Object?> get props => <Object?>[status, settings];
}
