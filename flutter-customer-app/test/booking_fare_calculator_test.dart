import 'package:flutter_test/flutter_test.dart';
import 'package:qorz_customer/booking_fare_calculator.dart';

void main() {
  group('BookingFareCalculator', () {
    test('city sedan non-AC uses minimum and per-km after 4 km', () {
      expect(
        BookingFareCalculator.cabFare(vehicle: 'Sedan', distanceKm: 3, cityTrip: true, ac: false, pickupHour: 12),
        119,
      );
      expect(
        BookingFareCalculator.cabFare(vehicle: 'Sedan', distanceKm: 10, cityTrip: true, ac: false, pickupHour: 12),
        239,
      );
    });

    test('city AC rate and night charge are applied', () {
      expect(
        BookingFareCalculator.cabFare(vehicle: 'Hatchback', distanceKm: 5, cityTrip: true, ac: true, pickupHour: 23),
        177,
      );
    });

    test('outstation sedan includes one-way per-km rate and bata', () {
      expect(
        BookingFareCalculator.cabFare(vehicle: 'Sedan', distanceKm: 100, cityTrip: false, ac: false, pickupHour: 12),
        1950,
      );
    });

    test('city rental uses selected package rate', () {
      expect(
        BookingFareCalculator.rentalFare(vehicle: 'Ertiga', distanceKm: 20, cityTrip: true, packageIndex: 1),
        3050,
      );
    });

    test('outstation rental applies minimum 300 km per day', () {
      expect(
        BookingFareCalculator.rentalFare(vehicle: 'Hatchback', distanceKm: 50, cityTrip: false, packageIndex: 0),
        3900,
      );
    });
  });
}
