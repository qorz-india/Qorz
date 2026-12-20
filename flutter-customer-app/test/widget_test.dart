import 'package:flutter_test/flutter_test.dart';
import 'package:qorz_customer/main.dart';

void main() {
  test('QORZ brand palette is configured', () {
    expect(qorzCream.value, 0xFFFFF8E7);
    expect(qorzOrange.value, 0xFFFF6B00);
  });
}
