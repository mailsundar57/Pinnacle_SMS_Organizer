# Pinnacle SMS Organizer Privacy Policy

**Effective date:** October 31, 2026  
**Publisher:** [Replace with publisher's legal name]  
**Contact:** [Replace with a monitored privacy contact email before distribution]

Pinnacle SMS Organizer organizes SMS messages on your Android device. This policy describes the app's current behavior. The publisher must replace the bracketed publisher/contact details and publish this policy at a stable public URL before submitting the app to Google Play or another store that requires one.

## Information the app accesses

When you select Pinnacle as the default SMS app and grant the requested permissions, the app accesses SMS message addresses, message text, timestamps, read state, and message type through Android's SMS provider and SMS delivery APIs. It uses this information to show conversations, classify messages on-device, extract OTP and transaction details for display, send messages you compose, and show incoming-message notifications.

Contacts access (`READ_CONTACTS`) is strictly optional and is never requested automatically during SMS onboarding. If you explicitly opt in (from Settings or New Message), contact names and thumbnail photos are read strictly on-device to display friendly sender names and recipient autocomplete suggestions and are never transmitted off your phone.

## On-device processing and sharing

Message classification and OTP/transaction extraction run locally. The app has no analytics, advertising, or remote messaging SDKs and does not declare Android's `INTERNET` permission. The app does not transmit SMS content to the publisher or other services. Android and the mobile carrier process messages as part of normal telephony service, outside the app publisher's control.

Incoming-message notifications may display the sender and message text on the device, subject to Android notification settings and lock-screen privacy settings.

## Local storage and retention

The app stores user category overrides and local conversation read/pin state in its on-device database. The app does not intentionally back up this database; Android app backup is disabled in the manifest. These preferences remain until app data is cleared or the app is uninstalled. SMS message records are managed through Android's system SMS provider while Pinnacle is the default SMS app; the app currently does not provide an in-app bulk-delete feature.

If you change your default SMS app, Pinnacle stops querying the system SMS provider. Android's system message database and carrier retention are governed by Android, your device manufacturer, and your carrier.

## Permissions and your choices

SMS permissions are requested only after the system default-SMS role flow. You can decline or revoke permissions in Android Settings. Without the default role and `READ_SMS`, the app uses demo content. Without `SEND_SMS`, sending is unavailable. Without `RECEIVE_SMS`, new SMS delivery to Pinnacle is unavailable. Notification permission is optional and can be controlled separately in Settings.

Android may require an additional user confirmation before a locally installed app can become the default SMS app. This confirmation is controlled by Android and must be completed in the app's system App info screen. Pinnacle cannot grant or bypass it.

## Children's privacy

Pinnacle SMS Organizer is a general-purpose utility and is not designed specifically for children. The publisher should add any age-specific terms required for the intended distribution regions before release.

## Changes and contact

The publisher may update this policy when app behavior changes. The release policy should be versioned and accessible from the store listing and, preferably, from within the app. For privacy questions or requests, contact: **[Replace with a monitored privacy contact email before distribution]**.
