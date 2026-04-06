part of 'permissions_bloc.dart';

sealed class PermissionsEvent extends Equatable {
  const PermissionsEvent();

  @override
  List<Object?> get props => const <Object?>[];
}

class PermissionsLoaded extends PermissionsEvent {
  const PermissionsLoaded();
}

class PermissionsRefresh extends PermissionsEvent {
  const PermissionsRefresh();
}

class PermissionsRequestAll extends PermissionsEvent {
  const PermissionsRequestAll();
}

class PermissionsRequestIgnoreBatteryOptimizations extends PermissionsEvent {
  const PermissionsRequestIgnoreBatteryOptimizations();
}

class PermissionsRequestDeviceAdmin extends PermissionsEvent {
  const PermissionsRequestDeviceAdmin();
}
