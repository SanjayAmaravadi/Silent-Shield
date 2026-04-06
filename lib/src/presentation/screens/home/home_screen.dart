import 'package:flutter/material.dart';
import 'package:flutter_bloc/flutter_bloc.dart';

import 'dart:async';

import '../../../core/platform/threat_platform_api.dart';
import '../../../di/injection.dart';
import '../../../domain/entities/app_settings.dart';
import '../../bloc/app_bloc.dart';
import '../../bloc/threat_bloc.dart';
import '../setup/setup_wizard_screen.dart';

class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key});

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  Timer? _syncTimer;

  void _startSyncTimer() {
    _syncTimer?.cancel();
    _syncTimer = Timer.periodic(const Duration(seconds: 2), (_) {
      if (!mounted) return;
      context.read<ThreatBloc>().add(const SyncThreatStatus());
    });
  }

  void _stopSyncTimer() {
    _syncTimer?.cancel();
    _syncTimer = null;
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      context.read<ThreatBloc>().add(const SyncThreatStatus());
    });

    _startSyncTimer();
  }

  @override
  void dispose() {
    _stopSyncTimer();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _startSyncTimer();
      context.read<ThreatBloc>().add(const SyncThreatStatus());
    } else {
      _stopSyncTimer();
    }
  }

  @override
  Widget build(BuildContext context) {
    final AppState appState = context.watch<AppBloc>().state;
    final settings = appState.settings;

    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        foregroundColor: Colors.white,
        actions: <Widget>[
          IconButton(
            onPressed: settings == null
                ? null
                : () {
                    Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => SetupWizardScreen(
                          initial: settings,
                          isEditing: true,
                        ),
                      ),
                    );
                  },
            icon: const Icon(Icons.settings),
          ),
        ],
      ),
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: <Widget>[
              const SizedBox(height: 12),
              BlocBuilder<ThreatBloc, ThreatState>(
                builder: (BuildContext context, ThreatState state) {
                  final String modeText =
                      state.mode == ThreatMode.safe ? 'SAFE MODE' : 'THREAT MODE';

                  return Text(
                    modeText,
                    textAlign: TextAlign.center,
                    style: const TextStyle(
                      color: Colors.white,
                      fontSize: 28,
                      fontWeight: FontWeight.w800,
                      letterSpacing: 1.2,
                    ),
                  );
                },
              ),
              const Spacer(),
              BlocBuilder<ThreatBloc, ThreatState>(
                builder: (BuildContext context, ThreatState state) {
                  final bool isThreat = state.mode == ThreatMode.threat;

                  if (settings == null) {
                    return const SizedBox(height: 180);
                  }

                  if (isThreat) {
                    return SizedBox(
                      height: 180,
                      child: ElevatedButton(
                        onPressed: () {
                          Navigator.of(context).push(
                            MaterialPageRoute<void>(
                              builder: (_) => _DeactivateScreen(
                                settings: settings,
                                threatBloc: context.read<ThreatBloc>(),
                              ),
                            ),
                          );
                        },
                        style: ElevatedButton.styleFrom(
                          backgroundColor: Colors.grey.shade900,
                          foregroundColor: Colors.white,
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(16),
                          ),
                        ),
                        child: const Text(
                          'DEACTIVATE',
                          style: TextStyle(
                            fontSize: 36,
                            fontWeight: FontWeight.w900,
                            letterSpacing: 1.0,
                          ),
                        ),
                      ),
                    );
                  }

                  return Column(
                    children: <Widget>[
                      SizedBox(
                        height: 90,
                        width: double.infinity,
                        child: ElevatedButton(
                          onPressed: () {
                            context.read<ThreatBloc>().add(
                                  ActivateThreatMode(
                                    settings: settings,
                                    beep: false,
                                  ),
                                );
                          },
                          style: ElevatedButton.styleFrom(
                            backgroundColor: Colors.red,
                            foregroundColor: Colors.white,
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(16),
                            ),
                          ),
                          child: const Text(
                            'THREAT MODE',
                            style: TextStyle(
                              fontSize: 24,
                              fontWeight: FontWeight.w900,
                              letterSpacing: 1.0,
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(height: 16),
                      SizedBox(
                        height: 90,
                        width: double.infinity,
                        child: ElevatedButton(
                          onPressed: () {
                            context.read<ThreatBloc>().add(
                                  ActivateThreatMode(
                                    settings: settings,
                                    beep: true,
                                  ),
                                );
                          },
                          style: ElevatedButton.styleFrom(
                            backgroundColor: Colors.orange.shade800,
                            foregroundColor: Colors.white,
                            shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(16),
                            ),
                          ),
                          child: const Text(
                            'THREAT + BEEP',
                            style: TextStyle(
                              fontSize: 24,
                              fontWeight: FontWeight.w900,
                              letterSpacing: 1.0,
                            ),
                          ),
                        ),
                      ),
                    ],
                  );
                },
              ),
              const Spacer(),
              if (settings == null)
                const Text(
                  'Loading configuration...',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Colors.white70),
                )
              else ...<Widget>[
                Text(
                  'Contacts: ${settings.emergencyContacts.length} | Camera: ${settings.cameraCaptureIntervalSeconds}s',
                  textAlign: TextAlign.center,
                  style: const TextStyle(color: Colors.white70),
                ),
                const SizedBox(height: 16),
                OutlinedButton(
                  onPressed: () async {
                    try {
                      await sl<ThreatPlatformApi>().debugEvidenceCaptureOnce(
                        durationSeconds: settings.cameraCaptureIntervalSeconds.clamp(3, 60),
                      );
                      if (!context.mounted) return;
                      ScaffoldMessenger.of(context).showSnackBar(
                        SnackBar(
                          content: Text(
                            'Debug capture started (${settings.cameraCaptureIntervalSeconds.clamp(3, 60)}s clip). '
                            'Check logcat tag EvidenceCapture; files are under app files/evidence.',
                          ),
                        ),
                      );
                    } catch (e) {
                      if (!context.mounted) return;
                      ScaffoldMessenger.of(context).showSnackBar(
                        SnackBar(content: Text('Debug capture failed: $e')),
                      );
                    }
                  },
                  style: OutlinedButton.styleFrom(
                    foregroundColor: Colors.amber,
                    side: const BorderSide(color: Colors.amber),
                  ),
                  child: const Text('DEBUG: Test video + photos once'),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class _DeactivateScreen extends StatelessWidget {
  const _DeactivateScreen({required this.settings, required this.threatBloc});

  final AppSettings settings;
  final ThreatBloc threatBloc;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        foregroundColor: Colors.white,
        title: const Text('Deactivate'),
      ),
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: <Widget>[
              const Text(
                'Deactivation must be deliberate.',
                style: TextStyle(color: Colors.white, fontSize: 18),
              ),
              const SizedBox(height: 24),
              SizedBox(
                height: 80,
                child: ElevatedButton(
                  onPressed: () {
                    threatBloc.add(
                          DeactivateThreatMode(settings: settings),
                        );
                    Navigator.of(context).pop();
                  },
                  style: ElevatedButton.styleFrom(
                    backgroundColor: Colors.green,
                    foregroundColor: Colors.white,
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(16),
                    ),
                  ),
                  child: const Text(
                    'I AM SAFE',
                    style: TextStyle(
                      fontSize: 24,
                      fontWeight: FontWeight.w800,
                      letterSpacing: 1.0,
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
