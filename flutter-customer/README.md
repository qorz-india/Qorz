# QORZ Customer Flutter migration

Target branch: `native-android-customer`

This folder is the new Flutter/Dart implementation. The existing Kotlin/Jetpack Compose app under `native-android/` is retained as the migration reference and fallback until feature parity is reached. It is not deleted or modified by this migration scaffold.

## Current migration checkpoint

- Flutter project source created in `flutter-customer/`.
- WhatsApp OTP send/verify calls the existing QORZ endpoints.
- Supabase session tokens are stored with `flutter_secure_storage`.
- Customer shell with Home, Bookings, Help and Profile navigation is in place.
- Bookings list reads the authenticated customer's rows from Supabase REST.

## Not yet release-ready

The following Kotlin features still require a complete Dart port and live integration testing: Photon India place search, GPS and map pin selection, OSRM route geometry/ETA, City/Outstation classification, exact fare rules for Cab/Driver/Rental, Seat Sharing RPC/table flow, booking insert and `notify-partner-booking` dispatch, realtime status/assignment tracking, cancellation, trip OTP, receipts, editable profile, notifications, wallet/payment and push registration.

Do not distribute an APK from this checkpoint as a finished booking app. The Home screen intentionally does not submit a booking until the production booking and fare contracts have been ported.

## Build

From this directory:
```sh
flutter pub get
flutter analyze
flutter build apk --release --target-platform android-arm64
```

The GitHub Actions workflow generates the standard Android Flutter platform project during CI, then analyzes and builds the APK.
