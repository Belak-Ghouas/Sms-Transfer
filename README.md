# Sms Transfer
a way to redirect messages from phone to external api
available on android play store [Sms Transfer pipe](https://play.google.com/store/apps/details?id=com.sms.pipe)

After Slack authorization, the companion website can return to the app through
`smstransfer://slack-connected`. The app resumes through its normal sign-in
check and refreshes the account's Slack connection. Some browsers require the
user to tap the website's open-app button.

The [Play Store icon](app/play-store-icon.png) is a 512 × 512 PNG for the store
listing; launcher icons are included in the Android resources.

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

The login screen and main activity display adaptive banners separated from
controls. New users acknowledge the in-app privacy policy before login; ads
initialize only after acknowledgement and UMP permits requests. Ad privacy
options are shown on the login screen and in Profile when required by UMP.
SMS content, senders, recipients, and account details are not
added to ad requests.

The integration uses Mobile Ads 25.5.0, UMP 4.0.0, Kotlin 2.3.20, and Room 2.8.4.
The compiler and Room updates are needed to read the SDK's Kotlin metadata.

[Release ad IDs](app/src/main/res/values/ads.xml) configure the production AdMob
app and separate main and login banner units. [Debug overrides](app/src/debug/res/values/ads.xml) use
Google's sample IDs so development builds do not request live ads.

Before a production release:

1. Confirm that the configured production app ID (`ca-app-pub-...~...`) and banner
   IDs (`ca-app-pub-.../...`) match the intended AdMob app and banner units. Keep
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
activity recreation, background/resume, login/sign-up, keyboard visibility,
and banner spacing on small screens.
Use UMP's documented debug settings to force EEA geography on test devices when
testing your production consent message. Never use live ad requests for testing.

Release builds use R8 and the SDKs' bundled keep rules. After changing keep
rules, test a minified release build, including ad consent, banner loading,
Firebase, sign-in, and Slack forwarding. The bundle contains final R8 statistics
in `BUNDLE-METADATA/com.android.tools/r8.json`; each `no*Percentage` value is
the percentage excluded from that optimization.

## Firebase Analytics

Firebase Analytics automatically collects usage events from app startup,
including before the privacy policy is acknowledged. The in-app policy
discloses this collection; acknowledgement is not recorded as an Analytics
consent signal. Analytics advertising-ID collection and ad-personalization
signals are disabled by default; AdMob has separate settings and data practices.
Do not add SMS content, phone numbers, email addresses, or account details to
Analytics events or user properties.

Enable Google Analytics for the Firebase project under **Project settings >
Integrations** if needed. To verify automatic events on a test device, run
`adb shell setprop debug.firebase.analytics.app com.sms.pipe` and check Firebase
Analytics DebugView. Afterwards disable debug mode with
`adb shell setprop debug.firebase.analytics.app .none.`.

Before release, update the companion-site privacy policy and Play Data safety
declarations, and review whether the app needs an Analytics consent flow for
its users and regions.

Build and run local tests with `./gradlew :app:assembleDebug :app:testDebugUnitTest`.

## Email forwarding

Email rules forward matching SMS messages to the verified account email through
the backend and Resend. New accounts verify their email on the website; existing
accounts verify when they create an email rule. The free limit is four
forwarding attempts per account per UTC day, subject to the shared Resend
quota. Failures are shown in Notifications, including when Android notification
permission is unavailable, or when an account change prevents queued delivery.
Temporary server failures are retried. Access tokens currently expire after ten
days; users must sign in again when their session expires.

If an email already has an unverified registration, the app directs its owner
to register again on the website with the desired credentials and verify the
email. Deploy the companion backend changes before shipping this Android
version so it can distinguish recovery from a new registration.
