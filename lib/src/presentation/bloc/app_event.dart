part of 'app_bloc.dart';

sealed class AppEvent extends Equatable {
  const AppEvent();

  @override
  List<Object?> get props => const <Object?>[];
}

class AppStarted extends AppEvent {
  const AppStarted();
}

class SetupCompleted extends AppEvent {
  const SetupCompleted(this.settings);

  final AppSettings settings;

  @override
  List<Object?> get props => <Object?>[settings];
}
