# Distribution checklist

Updated: November 29, 2026

## Prepared in this repository

- [x] Target/compile API 36 with `minSdk = 33` (Android 13–16) and AGP 8.9.1 / Gradle 8.11.1.
- [x] Keep message classification 100% on-device with zero `INTERNET` permission or analytics SDKs.
- [x] Explicit Room database migrations (`v1 → v2 → v3`, no destructive fallback) with persistent classification cache (`message_classifications`), drafts, archive, and blocked senders.
- [x] Optional on-device `READ_CONTACTS` integration (names, photos, contact picker, live autocomplete, Call & Add to Contacts) with phone number normalization (`PhoneNumberNormalizer`).
- [x] Existing MMS reading, inline image/media display, and OMA WAP Push MMS notification parser/downloader (`SmsManager.downloadMultimediaMessage`).
- [x] Everyday messaging features: inline reply with GSM-7/Unicode segment counter, delivery reports (`✓`/`✓✓`), date separators, clickable links with domain-safety prompt, forward/share, drafts, archive, Mark All Read, system-integrated sender blocking, and Dual-SIM selector.
- [x] Rich `MessagingStyle` notifications with `RemoteInput` Direct Reply, per-category notification channels & mute switches, active-conversation suppression, and lock-screen privacy.
- [x] Organizer extras: monthly transaction summary card, "Hide expired OTPs" filter, settings & rules export/import backup (no SMS text), Hindi localization (`values-hi`), and privacy-safe local crash logger.
- [x] Disable Android app-data backup (`android:allowBackup="false"`), enable R8 + resource shrinking, externalize `PINNACLE_*` signing secrets, add adaptive launcher icons, Apache-2.0 license, and Fastlane/F-Droid metadata.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintVitalRelease`, `assembleRelease`, and `bundleRelease` on the API 36 toolchain.

## Required before Google Play internal testing

- [x] Scope disclosure: supports SMS sending/receiving and MMS viewing/receiving; sending MMS and RCS chat are not supported in v1.1.0. Disclosed in store metadata, Settings, and Privacy Policy.
- [ ] Run physical-device verification matrix on Android 13, 14, 15, and 16: real SMS send/receive, delivery ticks, multipart SMS, incoming MMS download/display, Direct Reply & Copy OTP notifications, `RESPOND_VIA_MESSAGE`, Dual-SIM switching, role denial, permission revocation, and switching default SMS apps.
- [ ] Replace publisher/contact placeholders in `PRIVACY_POLICY.md`, publish it at a stable public HTTPS URL, and add that URL in Play Console.
- [ ] Complete Play Console **SMS/Call Log Permissions Declaration** (core use case: Default SMS handler) with a screen-recorded demo video, plus Data Safety and Content Rating forms.
- [ ] Generate and securely back up the release upload keystore outside git, configure the four `PINNACLE_*` Gradle properties, and build a signed release AAB (`./gradlew bundleRelease`).
- [ ] Upload to Play Internal Testing track, review Play Pre-launch Report, and verify store-install behavior (Android 15/16 Restricted Settings should not trigger on Play-installed builds).

## Required before F-Droid submission

- [x] Confirm all bundled dependencies and build plugins are free software (AndroidX, Kotlin, Compose, Room, JUnit) and available from accepted source repositories.
- [x] Provide Fastlane/F-Droid metadata (`fastlane/metadata/android/en-US/`).
- [ ] Add final hosted privacy policy URL and complete physical-device verification across Android 13–16 (`minSdk = 33`).
