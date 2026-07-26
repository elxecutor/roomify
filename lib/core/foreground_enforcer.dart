import 'package:flutter/widgets.dart';

class ForegroundEnforcer with WidgetsBindingObserver {
  final VoidCallback onBackgrounded;
  final VoidCallback onForegrounded;

  ForegroundEnforcer({
    required this.onBackgrounded,
    required this.onForegrounded,
  }) {
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    switch (state) {
      case AppLifecycleState.resumed:
        onForegrounded();
        break;
      case AppLifecycleState.paused:
      case AppLifecycleState.inactive:
      case AppLifecycleState.detached:
      case AppLifecycleState.hidden:
        onBackgrounded();
        break;
    }
  }

  void dispose() => WidgetsBinding.instance.removeObserver(this);
}
