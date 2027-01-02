import 'package:flutter/material.dart';
import 'package:fluttertoast/fluttertoast.dart';
import 'package:openbot_controller/screens/component/api_key_dialog.dart';
import 'package:openbot_controller/services/assistant/assistant_settings.dart';

/// Drawer row for the voice assistant: opens the API key popup.
class AssistantSettingsSection extends StatefulWidget {
  const AssistantSettingsSection({super.key});

  @override
  State<AssistantSettingsSection> createState() => _AssistantSettingsSectionState();
}

class _AssistantSettingsSectionState extends State<AssistantSettingsSection> {
  static const _blue = Color(0xFF0071C5);

  bool _hasKey = false;

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    final hasKey = (await AssistantSettings.apiKey()).isNotEmpty;
    if (mounted) setState(() => _hasKey = hasKey);
  }

  Future<void> _openDialog() async {
    if (!await showApiKeyDialog(context)) return;
    Fluttertoast.showToast(msg: 'API key saved. Tap the mic to talk.');
    await _refresh();
  }

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(left: 30, right: 20, top: 35, bottom: 24),
      child: Row(
        children: [
          const Text(
            'Voice',
            style: TextStyle(
              fontSize: 20,
              fontWeight: FontWeight.w500,
              color: _blue,
            ),
          ),
          const SizedBox(width: 24),
          Flexible(
            child: OutlinedButton.icon(
              onPressed: _openDialog,
              icon: const Icon(Icons.key, size: 18),
              label: Text(
                _hasKey ? 'Change API key' : 'Add API key',
                overflow: TextOverflow.ellipsis,
              ),
              style: OutlinedButton.styleFrom(
                foregroundColor: Colors.white,
                side: const BorderSide(color: _blue),
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
