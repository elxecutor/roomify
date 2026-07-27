import 'package:flutter/material.dart';
import 'screens/role_picker_screen.dart';
import 'screens/professor_test_screen.dart';
import 'screens/student_test_screen.dart';

class RoomifyApp extends StatelessWidget {
  const RoomifyApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Roomify',
      theme: ThemeData(
        colorSchemeSeed: Colors.indigo,
        useMaterial3: true,
        brightness: Brightness.light,
      ),
      initialRoute: '/',
      routes: {
        '/': (context) => const RolePickerScreen(),
        '/professor': (context) => const ProfessorTestScreen(),
        '/student': (context) => const StudentTestScreen(),
      },
    );
  }
}
