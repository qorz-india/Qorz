class VehicleCityRate {
  const VehicleCityRate(this.minimum, this.nonAcPerKm, this.acPerKm);
  final double minimum;
  final double nonAcPerKm;
  final double acPerKm;
}

class VehicleOutstationRate {
  const VehicleOutstationRate(this.oneWayPerKm, this.roundTripPerKm, this.driverBata);
  final double oneWayPerKm;
  final double roundTripPerKm;
  final double driverBata;
}

class BookingFareCalculator {
  static const Map<String, VehicleCityRate> cityRates = {
    'Hatchback': VehicleCityRate(105, 18, 22),
    'Sedan': VehicleCityRate(119, 20, 24),
    'Ertiga': VehicleCityRate(159, 22, 25),
    'Crysta': VehicleCityRate(179, 26, 28),
  };

  static const Map<String, VehicleOutstationRate> outstationRates = {
    'Hatchback': VehicleOutstationRate(15, 12, 300),
    'Sedan': VehicleOutstationRate(16, 13, 350),
    'Ertiga': VehicleOutstationRate(18, 16, 400),
    'Crysta': VehicleOutstationRate(25, 20, 500),
  };

  static const Map<String, double> rentalExtraKmRates = {
    'Hatchback': 18,
    'Sedan': 20,
    'Ertiga': 22,
    'Crysta': 26,
  };

  static const Map<String, double> rentalExtraHourRates = {
    'Hatchback': 250,
    'Sedan': 275,
    'Ertiga': 350,
    'Crysta': 400,
  };

  static const Map<String, List<double>> cityRentalPackages = {
    'Hatchback': [1150, 2150, 3150],
    'Sedan': [1300, 2400, 3500],
    'Ertiga': [1650, 3050, 4450],
    'Crysta': [1900, 3500, 5100],
  };

  static double cabFare({
    required String vehicle,
    required double distanceKm,
    required bool cityTrip,
    required bool ac,
    required int pickupHour,
  }) {
    if (distanceKm <= 0 || !distanceKm.isFinite || pickupHour < 0 || pickupHour > 23) return 0;
    if (cityTrip) {
      final rate = cityRates[vehicle];
      if (rate == null) return 0;
      final perKm = ac ? rate.acPerKm : rate.nonAcPerKm;
      final base = rate.minimum + (distanceKm > 4 ? (distanceKm - 4) * perKm : 0);
      return base + (pickupHour >= 23 || pickupHour < 5 ? 50 : 0);
    }
    final rate = outstationRates[vehicle];
    return rate == null ? 0 : distanceKm * rate.oneWayPerKm + rate.driverBata;
  }

  static double rentalFare({
    required String vehicle,
    required double distanceKm,
    required bool cityTrip,
    required int packageIndex,
    int days = 1,
  }) {
    if (cityTrip) {
      final packages = cityRentalPackages[vehicle];
      if (packages == null || packageIndex < 0 || packageIndex >= packages.length) return 0;
      return packages[packageIndex];
    }
    final rate = outstationRates[vehicle];
    if (rate == null || distanceKm <= 0 || !distanceKm.isFinite || days < 1) return 0;
    final totalKm = distanceKm * 2;
    return (totalKm > days * 300 ? totalKm : days * 300) * rate.roundTripPerKm + rate.driverBata * days;
  }

  static double rentalExtraKmRate(String vehicle) => rentalExtraKmRates[vehicle] ?? 0;
  static double rentalExtraHourRate(String vehicle) => rentalExtraHourRates[vehicle] ?? 0;

  static String displayName(String vehicle) => vehicle == 'Crysta' ? 'Innova' : vehicle;
}
