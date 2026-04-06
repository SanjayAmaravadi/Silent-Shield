import 'package:flutter/material.dart';
import 'package:flutter_bloc/flutter_bloc.dart';
import 'package:permission_handler/permission_handler.dart';

import '../../../core/platform/threat_platform_api.dart';
import '../../../domain/entities/app_settings.dart';
import '../../../di/injection.dart';
import '../../bloc/app_bloc.dart';

class SetupWizardScreen extends StatefulWidget {
  const SetupWizardScreen({super.key, required this.initial, this.isEditing = false});

  final AppSettings initial;
  final bool isEditing;

  @override
  State<SetupWizardScreen> createState() => _SetupWizardScreenState();
}

class _SetupWizardScreenState extends State<SetupWizardScreen> {
  /// 0 = SIM step (first-time setup only), 1 = main form.
  int _onboardingStep = 0;

  late final TextEditingController _contactsController;
  late final TextEditingController _policeController;
  late final TextEditingController _shakeController;
  late final TextEditingController _rotationController;
  late final TextEditingController _intervalController;

  @override
  void initState() {
    super.initState();
    _contactsController = TextEditingController(
      text: widget.initial.emergencyContacts.join(', '),
    );
    _policeController = TextEditingController(text: widget.initial.policeStationNumber);
    _shakeController = TextEditingController(text: widget.initial.shakeCount.toString());
    _rotationController =
        TextEditingController(text: widget.initial.rotationThresholdDegrees.toString());
    _intervalController =
        TextEditingController(text: widget.initial.cameraCaptureIntervalSeconds.toString());
  }

  @override
  void dispose() {
    _contactsController.dispose();
    _policeController.dispose();
    _shakeController.dispose();
    _rotationController.dispose();
    _intervalController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final bool showSimFirstStep = !widget.isEditing && _onboardingStep == 0;

    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        foregroundColor: Colors.white,
        title: Text(widget.isEditing ? 'Settings' : 'Initial Setup'),
        leading: widget.isEditing
            ? null
            : (_onboardingStep == 1)
                ? IconButton(
                    icon: const Icon(Icons.arrow_back),
                    onPressed: () => setState(() => _onboardingStep = 0),
                  )
                : null,
        automaticallyImplyLeading: widget.isEditing,
      ),
      body: SafeArea(
        child: showSimFirstStep
            ? _buildSimOnboardingStep(context)
            : ListView(
                padding: const EdgeInsets.all(16),
                children: <Widget>[
                  if (widget.isEditing) ..._simCard(context),
                  if (!widget.isEditing)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 8),
                      child: Text(
                        'Step 2 of 2',
                        style: TextStyle(color: Colors.white.withOpacity(0.7), fontSize: 14),
                      ),
                    ),
                  const Text(
                    'Complete setup to enable protection features.',
                    style: TextStyle(color: Colors.white, fontSize: 16),
                  ),
                  const SizedBox(height: 16),
                  _field(
                    label: 'Emergency contacts (comma separated)',
                    controller: _contactsController,
                    inputType: TextInputType.phone,
                  ),
                  _field(
                    label: 'Nearest police station number',
                    controller: _policeController,
                    inputType: TextInputType.phone,
                  ),
                  const SizedBox(height: 16),
                  _field(
                    label: 'Shake sensitivity (count)',
                    controller: _shakeController,
                    inputType: TextInputType.number,
                  ),
                  _field(
                    label: 'Rotation threshold (degrees, >= 500)',
                    controller: _rotationController,
                    inputType: TextInputType.number,
                  ),
                  _field(
                    label: 'Camera capture interval (seconds)',
                    controller: _intervalController,
                    inputType: TextInputType.number,
                  ),
                  const SizedBox(height: 24),
                  SizedBox(
                    height: 56,
                    child: ElevatedButton(
                      onPressed: () => _save(context),
                      style: ElevatedButton.styleFrom(
                        backgroundColor: Colors.red,
                        foregroundColor: Colors.white,
                      ),
                      child: Text(
                        widget.isEditing ? 'SAVE SETTINGS' : 'FINISH SETUP',
                        style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800),
                      ),
                    ),
                  ),
                ],
              ),
      ),
    );
  }

  List<Widget> _simCard(BuildContext context) {
    return <Widget>[
      Card(
        color: Colors.grey.shade900,
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: <Widget>[
              const Text(
                'SIM for emergency SMS',
                style: TextStyle(
                  color: Colors.white,
                  fontSize: 16,
                  fontWeight: FontWeight.w600,
                ),
              ),
              const SizedBox(height: 8),
              Text(
                'On dual-SIM phones, choose which SIM sends alerts.',
                style: TextStyle(color: Colors.white.withOpacity(0.75), fontSize: 14),
              ),
              const SizedBox(height: 12),
              OutlinedButton(
                onPressed: () => _promptSimSelection(context),
                child: const Text('Choose SIM'),
              ),
            ],
          ),
        ),
      ),
      const SizedBox(height: 16),
    ];
  }

  Widget _buildSimOnboardingStep(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: <Widget>[
          Text(
            'Step 1 of 2',
            style: TextStyle(color: Colors.white.withOpacity(0.7), fontSize: 14),
          ),
          const SizedBox(height: 8),
          const Text(
            'SIM for emergency SMS',
            style: TextStyle(color: Colors.white, fontSize: 22, fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: 16),
          Text(
            'If your phone has two SIM cards, you need to choose which one sends '
            'emergency text messages. Single-SIM phones pick that SIM automatically.',
            style: TextStyle(color: Colors.white.withOpacity(0.85), fontSize: 16, height: 1.4),
          ),
          const SizedBox(height: 32),
          SizedBox(
            height: 52,
            child: ElevatedButton(
              onPressed: () => _onSimStepContinue(context),
              style: ElevatedButton.styleFrom(
                backgroundColor: Colors.red,
                foregroundColor: Colors.white,
              ),
              child: const Text(
                'CONTINUE',
                style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _onSimStepContinue(BuildContext context) async {
    final PermissionStatus status = await Permission.phone.request();
    if (!context.mounted) return;
    if (!status.isGranted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Phone permission is needed to detect SIM cards.'),
        ),
      );
      return;
    }

    final ThreatPlatformApi api = sl<ThreatPlatformApi>();
    final Map<String, Object?> result = await api.checkAndPromptSimSelection();
    if (!context.mounted) return;

    final Object? err = result['error'];
    if (err == 'read_phone_state_denied') {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Phone permission was denied. You can enable it in system settings.'),
        ),
      );
      return;
    }

    setState(() => _onboardingStep = 1);
  }

  Future<void> _promptSimSelection(BuildContext context) async {
    final PermissionStatus status = await Permission.phone.request();
    if (!context.mounted) return;
    if (!status.isGranted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Grant Phone permission first.')),
      );
      return;
    }
    await sl<ThreatPlatformApi>().checkAndPromptSimSelection();
  }

  Widget _field({
    required String label,
    required TextEditingController controller,
    TextInputType? inputType,
  }) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: TextField(
        controller: controller,
        keyboardType: inputType,
        style: const TextStyle(color: Colors.white),
        decoration: InputDecoration(
          labelText: label,
          labelStyle: const TextStyle(color: Colors.white70),
          enabledBorder: const OutlineInputBorder(
            borderSide: BorderSide(color: Colors.white38),
          ),
          focusedBorder: const OutlineInputBorder(
            borderSide: BorderSide(color: Colors.red),
          ),
        ),
      ),
    );
  }

  Future<void> _save(BuildContext context) async {
    final SettingsRepository repo = sl<SettingsRepository>();

    final List<String> contacts = _contactsController.text
        .split(',')
        .map((String e) => e.trim())
        .where((String e) => e.isNotEmpty)
        .toList(growable: false);

    final int shake = int.tryParse(_shakeController.text.trim()) ?? 3;
    final int rotation = int.tryParse(_rotationController.text.trim()) ?? 500;
    final int interval = int.tryParse(_intervalController.text.trim()) ?? 10;

    final AppSettings updated = widget.initial.copyWith(
      emergencyContacts: contacts,
      policeStationNumber: _policeController.text.trim(),
      shakeCount: shake < 1 ? 3 : shake,
      rotationThresholdDegrees: rotation < 500 ? 500 : rotation,
      cameraCaptureIntervalSeconds: interval < 5 ? 5 : interval,
      isSetupComplete: true,
    );

    if (!context.mounted) return;
    context.read<AppBloc>().add(SetupCompleted(updated));

    if (widget.isEditing && Navigator.of(context).canPop()) {
      Navigator.of(context).pop();
    }
  }
}
