# QORZ Customer Flutter App

This isolated branch contains only Step 1 (Splash) and Step 2 (SMS OTP Login).

- Premium Flutter UI with the QORZ cream/orange palette.
- MSG91 OTP Widget via Android MethodChannel.
- Four-digit SMS OTP, SMS User Consent retrieval, auto-fill and automatic verification.
- Successful verification stores the QORZ session securely.
- No post-login Home screen is included.

Android applicationId remains aligned with the existing customer app: \`com.qorz.customer\`; Kotlin namespace: \`in.qorz.customer\`.
Run \`bash tooling/prepare_android.sh\` before building Android. The MSG91 template must issue exactly four digits.
