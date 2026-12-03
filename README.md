# Sms Transfer
a way to redirect messages from phone to external api
available on android play store [Sms Transfer pipe](https://play.google.com/store/apps/details?id=com.sms.pipe)

## Keeping the code simple

- Keep existing data, domain, and UI boundaries; do not add layers for one-line
  operations or introduce generic frameworks for individual screens.
- Fragments declare their ViewModel class explicitly, like activities. Avoid
  reflective generic-type discovery and unchecked casts.
- Koin owns the API client's singleton lifetime; the API factory does not need a
  second global cache.
- Use AndroidX text-listener helpers and lifecycle scopes instead of unused
  custom listeners or scopes. Keep application/background work separate.
- Keep consent and asynchronous-request guards: they prevent duplicate ads and
  stale requests after privacy changes, rather than adding optional complexity.

## AdMob development and release

The main activity displays an adaptive banner above bottom navigation, separated
from navigation controls. Ads initialize only after UMP permits requests and the
in-app privacy policy has been acknowledged. Ad privacy options are shown in
Profile when required by UMP. SMS content, senders, recipients, and account details are not
added to ad requests.

The integration uses Mobile Ads 25.5.0, UMP 4.0.0, Kotlin 2.3.20, and Room 2.8.4.
The compiler and Room updates are needed to read the SDK's Kotlin metadata.

[Release ad IDs](app/src/main/res/values/ads.xml) configure the production AdMob
app and banner unit. [Debug overrides](app/src/debug/res/values/ads.xml) use
Google's sample IDs so development builds do not request live ads.

Before a production release:

1. Confirm that the configured production app ID (`ca-app-pub-...~...`) and banner
   ID (`ca-app-pub-.../...`) match the intended AdMob app and banner unit. Keep
   Google's sample banner ID in debug builds. The `pub-...` publisher ID in
   app-ads.txt is neither of these IDs.
2. Publish the applicable consent messages in AdMob **Privacy & messaging**.
   UMP uses the configured app ID to retrieve them; the sample ID does not
   validate your production consent-message configuration. To test the actual
   configuration, temporarily use the production app ID in the debug override,
   but keep the sample banner ID so ads remain test ads.
3. Confirm app-ads.txt verification and app approval in AdMob.
4. Update Google Play **Contains ads**, **Advertising ID**, and **Data safety**
   declarations before distributing the ads-enabled build. Google's SDK
   [data disclosure](https://developers.google.com/admob/android/privacy/play-data-disclosure)
   covers IP address/general location, interactions, diagnostics, and device
   identifiers for advertising, analytics, and fraud prevention. Review the
   entire app's data flows, including SMS forwarding and Crashlytics, rather than
   treating this SDK list as the complete declaration.
5. Publish the updated companion-site privacy policy.
6. Increment the app version code before uploading a new Play release.

Validate on an emulator or registered test device: first-launch consent,
returning-user consent, offline consent/ad failures, privacy-option changes,
activity recreation, background/resume, and banner spacing on small screens.
Use UMP's documented debug settings to force EEA geography on test devices when
testing your production consent message. Never use live ad requests for testing.

Build and run local tests with `./gradlew :app:assembleDebug :app:testDebugUnitTest`.
