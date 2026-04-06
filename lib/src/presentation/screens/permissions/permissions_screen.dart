import 'package:flutter/material.dart';
import 'package:flutter_bloc/flutter_bloc.dart';
import 'package:permission_handler/permission_handler.dart';

import '../../bloc/permissions_bloc.dart';

class PermissionsScreen extends StatelessWidget {
  const PermissionsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        foregroundColor: Colors.white,
        title: const Text('Permissions'),
        actions: <Widget>[
          IconButton(
            onPressed: () {
              context.read<PermissionsBloc>().add(const PermissionsRefresh());
            },
            icon: const Icon(Icons.refresh),
          ),
        ],
      ),
      body: SafeArea(
        child: BlocBuilder<PermissionsBloc, PermissionsState>(
          builder: (BuildContext context, PermissionsState state) {
            if (state.status == PermissionsStatus.loading) {
              return const Center(
                child: CircularProgressIndicator(color: Colors.red),
              );
            }

            final List<_PermissionRow> rows = <_PermissionRow>[
              _PermissionRow(permission: Permission.sms, label: 'SMS'),
              _PermissionRow(
                permission: Permission.phone,
                label: 'Phone (dual SIM)',
              ),
              _PermissionRow(permission: Permission.location, label: 'Location'),
              _PermissionRow(
                permission: Permission.locationAlways,
                label: 'Background location',
              ),
              _PermissionRow(permission: Permission.camera, label: 'Camera'),
              _PermissionRow(
                permission: Permission.notification,
                label: 'Notifications',
              ),
            ];

            return Padding(
              padding: const EdgeInsets.all(16),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: <Widget>[
                  const Text(
                    'This app requires permissions to send emergency SMS, collect evidence, and keep Threat Mode running reliably.',
                    style: TextStyle(color: Colors.white, fontSize: 16),
                  ),
                  const SizedBox(height: 16),
                  Expanded(
                    child: ListView(
                      children: <Widget>[
                        ...rows.map(
                          (_PermissionRow row) =>
                              _buildPermissionStatusTile(state, row),
                        ),
                        const SizedBox(height: 12),
                        _buildSwitchTile(
                          title: 'Ignore battery optimizations',
                          enabled: state.ignoringBatteryOptimizations,
                          action: () {
                            context
                                .read<PermissionsBloc>()
                                .add(const PermissionsRequestIgnoreBatteryOptimizations());
                          },
                        ),
                        _buildSwitchTile(
                          title: 'Device admin enabled',
                          enabled: state.deviceAdminActive,
                          action: () {
                            context
                                .read<PermissionsBloc>()
                                .add(const PermissionsRequestDeviceAdmin());
                          },
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 12),
                  SizedBox(
                    height: 56,
                    child: ElevatedButton(
                      onPressed: () {
                        context.read<PermissionsBloc>().add(const PermissionsRequestAll());
                      },
                      style: ElevatedButton.styleFrom(
                        backgroundColor: Colors.red,
                        foregroundColor: Colors.white,
                      ),
                      child: const Text(
                        'GRANT / CHECK ALL',
                        style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800),
                      ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    state.allRequiredGranted
                        ? 'All requirements satisfied. Return to Home.'
                        : 'Complete all requirements to unlock Threat Mode.',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      color: state.allRequiredGranted ? Colors.green : Colors.white70,
                    ),
                  ),
                ],
              ),
            );
          },
        ),
      ),
    );
  }

  Widget _buildPermissionStatusTile(PermissionsState state, _PermissionRow row) {
    final PermissionStatus? status = state.runtimePermissions[row.permission];
    final bool granted = status?.isGranted ?? false;

    return ListTile(
      dense: true,
      title: Text(
        row.label,
        style: const TextStyle(color: Colors.white),
      ),
      subtitle: Text(
        status == null ? 'Unknown' : status.toString(),
        style: const TextStyle(color: Colors.white70),
      ),
      trailing: Icon(
        granted ? Icons.check_circle : Icons.error,
        color: granted ? Colors.green : Colors.red,
      ),
      onTap: () async {
        if (granted) return;
        await row.permission.request();
      },
    );
  }

  Widget _buildSwitchTile({
    required String title,
    required bool enabled,
    required VoidCallback action,
  }) {
    return ListTile(
      dense: true,
      title: Text(title, style: const TextStyle(color: Colors.white)),
      trailing: Icon(
        enabled ? Icons.check_circle : Icons.error,
        color: enabled ? Colors.green : Colors.red,
      ),
      onTap: enabled ? null : action,
    );
  }
}

class _PermissionRow {
  const _PermissionRow({required this.permission, required this.label});

  final Permission permission;
  final String label;
}
