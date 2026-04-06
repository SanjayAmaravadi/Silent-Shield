import 'package:flutter/material.dart';
import 'package:flutter_bloc/flutter_bloc.dart';

import 'di/injection.dart';
import 'core/platform/threat_platform_api.dart';
import 'domain/repositories/settings_repository.dart';
import 'presentation/bloc/app_bloc.dart';
import 'presentation/bloc/permissions_bloc.dart';
import 'presentation/bloc/threat_bloc.dart';
import 'presentation/screens/home/home_screen.dart';
import 'presentation/screens/permissions/permissions_screen.dart';
import 'presentation/screens/setup/setup_wizard_screen.dart';
import 'presentation/widgets/detection_bootstrapper.dart';

class SmartThreatApp extends StatelessWidget {
  const SmartThreatApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MultiRepositoryProvider(
      providers: <RepositoryProvider<dynamic>>[
        RepositoryProvider<SettingsRepository>.value(
          value: sl<SettingsRepository>(),
        ),
      ],
      child: MultiBlocProvider(
        providers: <BlocProvider<dynamic>>[
          BlocProvider<AppBloc>(
            create: (_) => AppBloc(
              settingsRepository: sl<SettingsRepository>(),
              threatPlatformApi: sl<ThreatPlatformApi>(),
            )..add(const AppStarted()),
          ),
          BlocProvider<PermissionsBloc>(
            create: (_) => PermissionsBloc(platformApi: sl<ThreatPlatformApi>())
              ..add(const PermissionsLoaded()),
          ),
          BlocProvider<ThreatBloc>(
            create: (_) => ThreatBloc(platformApi: sl<ThreatPlatformApi>()),
          ),
        ],
        child: BlocBuilder<AppBloc, AppState>(
          builder: (BuildContext context, AppState state) {
            return switch (state.status) {
              AppStatus.loading => const _LoadingScreen(),
              AppStatus.needsSetup => SetupWizardScreen(initial: state.settings!),
              AppStatus.ready => BlocBuilder<PermissionsBloc, PermissionsState>(
                  builder: (BuildContext context, PermissionsState pState) {
                    if (pState.status == PermissionsStatus.loading) {
                      return const _LoadingScreen();
                    }
                    return pState.allRequiredGranted
                        ? DetectionBootstrapper(
                            settings: state.settings!,
                            child: const HomeScreen(),
                          )
                        : const PermissionsScreen();
                  },
                ),
            };
          },
        ),
      ),
    );
  }
}

class _LoadingScreen extends StatelessWidget {
  const _LoadingScreen();

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: Colors.black,
      body: Center(
        child: CircularProgressIndicator(color: Colors.red),
      ),
    );
  }
}
