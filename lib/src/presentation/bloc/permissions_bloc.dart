import 'package:equatable/equatable.dart';
import 'package:flutter_bloc/flutter_bloc.dart';
import 'package:permission_handler/permission_handler.dart';

import '../../core/platform/threat_platform_api.dart';

part 'permissions_event.dart';
part 'permissions_state.dart';

class PermissionsBloc extends Bloc<PermissionsEvent, PermissionsState> {
  PermissionsBloc({required ThreatPlatformApi platformApi})
      : _platformApi = platformApi,
        super(const PermissionsState.loading()) {
    on<PermissionsLoaded>(_onLoaded);
    on<PermissionsRequestAll>(_onRequestAll);
    on<PermissionsRefresh>(_onRefresh);
    on<PermissionsRequestDeviceAdmin>(_onRequestDeviceAdmin);
    on<PermissionsRequestIgnoreBatteryOptimizations>(
      _onRequestIgnoreBatteryOptimizations,
    );
  }

  final ThreatPlatformApi _platformApi;

  static const List<Permission> _runtimePermissions = <Permission>[
    Permission.sms,
    Permission.phone,
    Permission.location,
    Permission.locationAlways,
    Permission.camera,
    Permission.notification,
  ];

  Future<void> _onLoaded(
    PermissionsLoaded event,
    Emitter<PermissionsState> emit,
  ) async {
    emit(const PermissionsState.loading());
    emit(await _computeState());
  }

  Future<void> _onRefresh(
    PermissionsRefresh event,
    Emitter<PermissionsState> emit,
  ) async {
    emit(await _computeState());
  }

  Future<void> _onRequestAll(
    PermissionsRequestAll event,
    Emitter<PermissionsState> emit,
  ) async {
    for (final Permission p in _runtimePermissions) {
      final PermissionStatus status = await p.status;
      if (!status.isGranted) {
        await p.request();
      }
    }
    emit(await _computeState());
  }

  Future<void> _onRequestDeviceAdmin(
    PermissionsRequestDeviceAdmin event,
    Emitter<PermissionsState> emit,
  ) async {
    await _platformApi.requestDeviceAdmin();
    emit(await _computeState());
  }

  Future<void> _onRequestIgnoreBatteryOptimizations(
    PermissionsRequestIgnoreBatteryOptimizations event,
    Emitter<PermissionsState> emit,
  ) async {
    await _platformApi.requestIgnoreBatteryOptimizations();
    emit(await _computeState());
  }

  Future<PermissionsState> _computeState() async {
    final Map<Permission, PermissionStatus> map = <Permission, PermissionStatus>{};
    for (final Permission p in _runtimePermissions) {
      map[p] = await p.status;
    }

    final bool deviceAdminActive = await _platformApi.isDeviceAdminActive();
    final bool ignoringBatteryOptimizations =
        await _platformApi.isIgnoringBatteryOptimizations();

    final bool runtimeGranted = map.values.every((PermissionStatus s) => s.isGranted);

    return PermissionsState.ready(
      runtimePermissions: map,
      deviceAdminActive: deviceAdminActive,
      ignoringBatteryOptimizations: ignoringBatteryOptimizations,
      allRequiredGranted: runtimeGranted && deviceAdminActive && ignoringBatteryOptimizations,
    );
  }
}
