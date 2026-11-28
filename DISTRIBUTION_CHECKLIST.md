# Distribution checklist

Updated: October 31, 2026

## Prepared in this repository

- [x] Target/compile API 36 and update Gradle/Android Gradle Plugin.
- [x] Keep message classification on-device and use public Android telephony APIs.
- [x] Remove unused `READ_CONTACTS` and non-default `SMS_RECEIVED` receiver.
- [x] Stop querying the SMS provider when Pinnacle is no longer the default SMS app.
- [x] Disable Android app-data backup.
- [x] Add a default-role denial recovery prompt that opens App info and explains the Android 15+ local-install confirmation path.
- [x] Enable R8 and resource shrinking for release builds.
- [x] Support optional release signing through Gradle properties or CI secrets.
- [x] Document the Apache-2.0 license and add a privacy policy draft.
- [x] Verify `testDebugUnitTest`, `assembleDebug`, `lintVitalRelease`, `assembleRelease` (R8 + resource shrinking), and `bundleRelease` (AAB) on the API 36 toolchain.
- [x] Implement `HeadlessSmsSendService` (`RESPOND_VIA_MESSAGE`), shared `SmsSender` with multipart send tracking, `goAsync()` receiver hardening, and failed-message retry.
- [x] Add daily-driver messaging UX: inline reply with GSM/Unicode segment counter, New Message FAB, message/conversation deletion, rich notifications (deep-link, Mark as Read, Copy OTP, lock-screen privacy), and Settings screen (theme & privacy).
- [x] Add classified-message caching, `ContentObserver` sync, and full-thread search.
- [x] Add Android Adaptive Launcher Icon (`mipmap-anydpi-v26`), monochrome notification icon, R8/ProGuard rules, and Fastlane/F-Droid store metadata (`fastlane/metadata/android/en-US/`).

## Required before Google Play internal testing

- [x] The product is SMS-only. No MMS permission or MMS processing is included; the inert WAP push receiver and MMS URI schemes remain only because Android requires them for SMS-role eligibility. Document this limitation clearly in the listing and privacy policy.
- [x] Implement `HeadlessSmsSendService` (`RESPOND_VIA_MESSAGE`) with shared `SmsSender`, `goAsync()` receiver hardening, multipart send tracking, and failed-message retry.
- [ ] Test SMS sending results, multipart messages, provider writes, duplicate delivery, notifications, role denial, permission denial/revocation, and switching default apps on physical devices.
- [ ] Replace publisher/contact placeholders in `PRIVACY_POLICY.md`, review it against the final implementation, publish it at a stable public URL, and put that URL in Play Console.
- [ ] Set up the Play app record and complete the SMS/Call Log permissions declaration with the SMS Organizer as the core use case.
- [ ] Generate and securely back up the release signing key. Configure the four `PINNACLE_*` Gradle properties outside source control. Build and inspect a signed release AAB.
- [ ] Increment `versionCode` for each Play upload and use `./gradlew bundleRelease` to produce `app/build/outputs/bundle/release/app-release.aab`.
- [ ] Run Play pre-launch checks and verify the release installed through the Play internal testing track. Do not use the debug APK to validate the store-install path for Android Restricted Settings.

## Required before F-Droid submission

- [x] Confirm all bundled dependencies and build plugins are free software (AndroidX, Kotlin, Compose, Room, JUnit) and available from accepted source repositories.
- [x] Provide Fastlane/F-Droid metadata (`fastlane/metadata/android/en-US/`).
- [ ] Add final hosted privacy policy URL and complete physical-device SMS verification across Android 8–16.

## User-device recovery for local APK installs

On Android 15 or later, a local APK may be blocked from the SMS role until the user opens **Settings → Apps → Pinnacle SMS Organizer → ⋮ → Allow restricted settings**. The app can open App info and explain this action, but Android requires the user to confirm there. Store-installed builds should be tested independently; installer recognition can vary by device.
