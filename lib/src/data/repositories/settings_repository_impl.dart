import '../../domain/entities/app_settings.dart';
import '../../domain/repositories/settings_repository.dart';
import '../datasources/settings_local_datasource.dart';

class SettingsRepositoryImpl implements SettingsRepository {
  SettingsRepositoryImpl(this._local);

  final SettingsLocalDataSource _local;

  @override
  Future<AppSettings> getSettings() async {
    return _local.readSettingsOrDefaults();
  }

  @override
  Future<void> saveSettings(AppSettings settings) async {
    await _local.writeSettings(settings);
  }
}
