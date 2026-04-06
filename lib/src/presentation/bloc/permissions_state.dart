part of 'permissions_bloc.dart';

enum PermissionsStatus { loading, ready }

class PermissionsState extends Equatable {
  const PermissionsState._({
    required this.status,
    required this.runtimePermissions,
    required this.deviceAdminActive,
    required this.ignoringBatteryOptimizations,
    required this.allRequiredGranted,
  });

  const PermissionsState.loading()
      : this._(
          status: PermissionsStatus.loading,
          runtimePermissions: const <Permission, PermissionStatus>{},
          deviceAdminActive: false,
          ignoringBatteryOptimizations: false,
          allRequiredGranted: false,
        );

  const PermissionsState.ready({
    required Map<Permission, PermissionStatus> runtimePermissions,
    required bool deviceAdminActive,
    required bool ignoringBatteryOptimizations,
    required bool allRequiredGranted,
  }) : this._(
          status: PermissionsStatus.ready,
          runtimePermissions: runtimePermissions,
          deviceAdminActive: deviceAdminActive,
          ignoringBatteryOptimizations: ignoringBatteryOptimizations,
          allRequiredGranted: allRequiredGranted,
        );

  final PermissionsStatus status;
  final Map<Permission, PermissionStatus> runtimePermissions;
  final bool deviceAdminActive;
  final bool ignoringBatteryOptimizations;
  final bool allRequiredGranted;

  @override
  List<Object?> get props => <Object?>[
        status,
        runtimePermissions,
        deviceAdminActive,
        ignoringBatteryOptimizations,
        allRequiredGranted,
      ];
}
