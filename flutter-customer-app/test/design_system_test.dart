import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import '../lib/design_system.dart';

void main() {
  Widget harness(Widget child) => MaterialApp(
        theme: QorzDesign.lightTheme(),
        home: Scaffold(body: Center(child: child)),
      );

  group('Customer design system', () {
    testWidgets('section header renders title and supporting copy', (tester) async {
      await tester.pumpWidget(harness(
        const QorzSectionHeader(
          title: 'Where are you going?',
          subtitle: 'Choose a service and plan your next ride.',
        ),
      ));

      expect(find.text('Where are you going?'), findsOneWidget);
      expect(find.text('Choose a service and plan your next ride.'), findsOneWidget);
    });

    testWidgets('surface card renders content within its reusable container', (tester) async {
      await tester.pumpWidget(harness(
        const QorzSurfaceCard(
          child: Text('Booking summary'),
        ),
      ));

      expect(find.text('Booking summary'), findsOneWidget);
      expect(find.byType(QorzSurfaceCard), findsOneWidget);
    });

    testWidgets('status pill displays the supplied booking state', (tester) async {
      await tester.pumpWidget(harness(
        const QorzStatusPill(
          label: 'HERO ARRIVED',
          color: QorzDesign.success,
        ),
      ));

      expect(find.text('HERO ARRIVED'), findsOneWidget);
    });

    testWidgets('global filled buttons meet the shared touch target', (tester) async {
      await tester.pumpWidget(harness(
        FilledButton(
          onPressed: () {},
          child: const Text('CONTINUE'),
        ),
      ));

      expect(tester.getSize(find.byType(FilledButton)).height, greaterThanOrEqualTo(52));
    });

    testWidgets('primary button dispatches its action', (tester) async {
      var tapped = false;
      await tester.pumpWidget(harness(
        QorzPrimaryButton(
          label: 'BOOK NOW',
          onPressed: () => tapped = true,
        ),
      ));

      await tester.tap(find.text('BOOK NOW'));
      await tester.pump();

      expect(tapped, isTrue);
    });


    testWidgets('feedback panel renders a clear empty state', (tester) async {
      await tester.pumpWidget(harness(
        const QorzFeedbackPanel(
          title: 'No bookings yet',
          message: 'Your QORZ bookings will appear here.',
          icon: Icons.route_outlined,
        ),
      ));

      expect(find.text('No bookings yet'), findsOneWidget);
      expect(find.text('Your QORZ bookings will appear here.'), findsOneWidget);
      expect(find.byIcon(Icons.route_outlined), findsOneWidget);
    });

    testWidgets('feedback panel retry action dispatches to its owner', (tester) async {
      var retried = false;
      await tester.pumpWidget(harness(
        QorzFeedbackPanel(
          title: 'Bookings could not be loaded',
          message: 'Connection unavailable.',
          isError: true,
          actionLabel: 'RETRY',
          onAction: () => retried = true,
        ),
      ));

      await tester.tap(find.text('RETRY'));
      await tester.pump();

      expect(retried, isTrue);
    });

    testWidgets('feedback panel loading state shows progress', (tester) async {
      await tester.pumpWidget(harness(
        const QorzFeedbackPanel(
          title: 'Loading your bookings',
          message: 'Please wait.',
          loading: true,
        ),
      ));

      expect(find.byType(CircularProgressIndicator), findsOneWidget);
      expect(find.text('Loading your bookings'), findsOneWidget);
    });

    testWidgets('loading primary button blocks repeat taps', (tester) async {
      var tapped = false;
      await tester.pumpWidget(harness(
        QorzPrimaryButton(
          label: 'BOOK NOW',
          loading: true,
          onPressed: () => tapped = true,
        ),
      ));

      expect(find.byType(CircularProgressIndicator), findsOneWidget);
      await tester.tap(find.byType(FilledButton));
      await tester.pump();

      expect(tapped, isFalse);
    });
  });
}
