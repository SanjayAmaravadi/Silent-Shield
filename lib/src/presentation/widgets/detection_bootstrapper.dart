import 'package:flutter/material.dart';

import '../../core/platform/threat_platform_api.dart';
import '../../di/injection.dart';
import '../../domain/entities/app_settings.dart';

class DetectionBootstrapper extends StatefulWidget {
  const DetectionBootstrapper({super.key, required this.settings, required this.child});

  final AppSettings settings;
  final Widget child;

  @override
  State<DetectionBootstrapper> createState() => _DetectionBootstrapperState();
}

class _DetectionBootstrapperState extends State<DetectionBootstrapper> {
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;

    WidgetsBinding.instance.addPostFrameCallback((_) async {
      try {
        await sl<ThreatPlatformApi>().startDetection(settings: widget.settings);
      } catch (_) {
        // Intentionally ignored; permissions screen should prevent this.
      }
    });
  }

  @override
  void didUpdateWidget(covariant DetectionBootstrapper oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.settings == widget.settings) return;

    WidgetsBinding.instance.addPostFrameCallback((_) async {
      try {
        final ThreatPlatformApi api = sl<ThreatPlatformApi>();
        await api.stopDetection();
        await Future<void>.delayed(const Duration(milliseconds: 150));
        await api.startDetection(settings: widget.settings);
      } catch (_) {}
    });
  }

  @override
  Widget build(BuildContext context) {
    return widget.child;
  }
}
