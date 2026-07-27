import 'package:flutter_test/flutter_test.dart';
import 'package:roomify/app.dart';

void main() {
  testWidgets('App launches to role picker', (WidgetTester tester) async {
    await tester.pumpWidget(const RoomifyApp());
    expect(find.text('Professor'), findsOneWidget);
    expect(find.text('Student'), findsOneWidget);
  });
}
