import 'package:flutter_foreground_task/flutter_foreground_task.dart';

class ForegroundServiceManager {
  static void init() {
    FlutterForegroundTask.init(
      androidNotificationOptions: AndroidNotificationOptions(
        channelId: 'roomify_attendance',
        channelName: 'Roomify Attendance',
        channelDescription: 'Shows when attendance collection is active',
        channelImportance: NotificationChannelImportance.LOW,
        priority: NotificationPriority.LOW,
      ),
      iosNotificationOptions: const IOSNotificationOptions(
        showNotification: true,
        playSound: false,
      ),
      foregroundTaskOptions: ForegroundTaskOptions(
        eventAction: ForegroundTaskEventAction.nothing(),
        autoRunOnBoot: false,
        autoRunOnMyPackageReplaced: false,
      ),
    );
  }

  static Future<void> startForegroundService() async {
    init();
    await FlutterForegroundTask.startService(
      notificationTitle: 'Roomify',
      notificationText: 'Attendance active',
    );
  }

  static Future<void> stopForegroundService() async {
    await FlutterForegroundTask.stopService();
  }
}
