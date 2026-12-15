# eSales Manager

[![Android CI](https://github.com/CDuyTinh/eSalesManagerV2/actions/workflows/android.yml/badge.svg)](https://github.com/CDuyTinh/eSalesManagerV2/actions/workflows/android.yml) [![Coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/CDuyTinh/eSalesManagerV2/badges/coverage.json)](https://github.com/CDuyTinh/eSalesManagerV2/actions/workflows/android.yml)

The supervisor's side of a field-sales system: see how the team's day and month are going, approve what reps send up, assign and plan work, ride a rep's route and coach them in the shop, and manage routes and targets. Reps use **[eSales SFA](https://github.com/CDuyTinh/eSalesSFAV2)**. Both apps share one Supabase (PostgreSQL) backend; its migrations and Edge Functions (the `mgr-*` ones are this app's) live in the SFA repository under [`supabase/`](https://github.com/CDuyTinh/eSalesSFAV2/tree/main/supabase).

Kotlin · Jetpack Compose · Hilt · Coroutines/Flow · Paging 3 · Retrofit · Supabase · OpenStreetMap

> All data is invented demo data (outlets, products, brands, people).

## Who uses it, and for what

The app follows a sales hierarchy: **supervisor** → **area manager** → **regional manager**. Each sees the reps under them (recursively), and area and regional managers can narrow every screen by region, area, distributor and supervisor.

| Tab | What is there |
|---|---|
| **Overview** | The team's day and month against target, product-group targets, sales trend, rep ranking; tap a rep to filter |
| **Tasks** | Team work plans (approve, reject, assign, edit, repeat daily or weekly) and a month calendar; **ride along with a rep** (check in together, score displays, count stock, order on the rep's behalf, POSM, market survey, customer feedback); **routes** (outlets, visit days and 4-week cycle, visit order, map, hand-over to another rep from a date); **EDAC coaching** in 8 steps; sales focus; distributor stock; editing outlets with a change history; rep targets |
| **Reports** | Nine reports: daily activity, monthly sales, orders (Paging 3), SKU volume, programme sign-ups, work results, coaching results, today's sales tracking, and a staff location map. Each exports to CSV for Excel |
| **Approvals** | Leave (with a calendar), new outlets (with photos, and a route to add them to), display / loyalty / POSM sign-ups, display results that confirm rewards, work plans; refusals take a reason, with common ones offered as chips |
| **More** | The manager's own working day (clock in/out), leave, work notes, notifications, settings (appearance, language, password) |

<p>
  <img src="docs/demo.gif" width="300" alt="A supervisor's minute in the app: Overview for a day in October, Hỏi nhanh asked for October's top three customers, then October's sales report">
</p>

*A real phone against the real backend: Overview for a day in October, **Hỏi nhanh** asked for October's top three customers, then October's sales report, where the same three head the list. Played by a read-only Maestro flow ([`.maestro/demo.yaml`](.maestro/demo.yaml)) and turned into this GIF by [`scripts/record-demo.sh`](scripts/record-demo.sh), which crops the phone's own bars away.*

<p>
  <img src="app/src/screenshots/DashboardTab_Dashboard.png" width="200" alt="Overview">
  <img src="app/src/screenshots/TeamPlansScreen_TeamPlans_dark.png" width="200" alt="The team's work plans, dark theme">
  <img src="app/src/screenshots/ApprovalMenu_ApprovalMenu.png" width="200" alt="Approvals">
  <img src="app/src/screenshots/LoginScreen_Login_en.png" width="200" alt="Sign-in, in English">
</p>

*Overview, the team's work plans in the dark theme, approvals, and sign-in in English. These are the screenshot tests' reference pictures, drawn from the app's previews with invented data; CI compares every change against them.*

## Engineering highlights

- **Permissions enforced by the database, not the app.** The team is a recursive query over the reporting line; every `mgr_*` function checks that the rep, outlet or route belongs to the caller's team, and a manager's approval writes the same tables the rep's app reads. A rep account is refused at sign-in.
- **Security on the phone, too:** the sign-in session is sealed with AES-256-GCM under a key generated in Android Keystore, instead of the SDK's plain JSON in shared preferences, and moved across on update without signing anyone out ([`EncryptedSessionManager.kt`](app/src/main/java/com/tinhcd/myesalesmanager/data/session/EncryptedSessionManager.kt)). An optional app lock asks for the phone's fingerprint, face or screen lock on opening and after two minutes away, keeps a half-filled form composed under the lock, and hides the app from the recent-apps preview ([`AppLock.kt`](app/src/main/java/com/tinhcd/myesalesmanager/core/security/AppLock.kt)). The staff map flags the clock-ins and calls a rep's phone said came from a mock location app. Connections to the backend are pinned to the public keys of the certificate authorities its CDN uses (Google Trust Services, Let's Encrypt, SSL.com), for OkHttp and Ktor alike, with an expiry date so a change of authority cannot lock the app out; a weekly job checks the backend still matches ([`network_security_config.xml`](app/src/main/res/xml/network_security_config.xml), [`check-pins.sh`](scripts/check-pins.sh)). Backups leave out the session and the location queue.
- **Hỏi nhanh: questions about the team, answered by an LLM from its own figures.** A manager types "Who hasn't made a visit today?"; an Edge Function ([`mgr-ask`](https://github.com/CDuyTinh/eSalesSFAV2/tree/main/supabase/functions/mgr-ask)) gives Gemini four read-only tools over the same database functions as the app's screens and runs them **with the manager's JWT**, so the model sees exactly what RLS lets that manager see and can change nothing. The key stays a server secret; each manager has 30 questions a day, counted and logged in the database; each answer says which figures it came from, and data inside the figures is never treated as instructions. The tool loop is tested against a scripted model ([`agent_test.ts`](https://github.com/CDuyTinh/eSalesSFAV2/blob/main/supabase/functions/mgr-ask/agent_test.ts)).
- **The model's view beside the rep's, on display results.** Where a rep scored a display with the AI's help ([SFA](https://github.com/CDuyTinh/eSalesSFAV2)), the result a supervisor decides the reward on says how often the model disagreed with the rep, and its latest note.
- **One definition of every figure.** Reports call the same database functions as the rep's app with a list of reps, so a supervisor's number for a rep is the rep's own number.
- **Ride-along reuses the rep's visit model.** The supervisor's call is a visit of their own linked to the rep, so display scoring, stock counts and photos use the SFA's functions unchanged; an order taken on the rep's behalf is credited to the rep ([`WorkWithVisitScreen.kt`](app/src/main/java/com/tinhcd/myesalesmanager/feature/workwith/WorkWithVisitScreen.kt)).
- **Maps without an API key:** OpenStreetMap via osmdroid for the staff map (each rep's path, visits and last position) and route maps ([`MapReportScreen.kt`](app/src/main/java/com/tinhcd/myesalesmanager/feature/report/MapReportScreen.kt)).
- **CSV export** of any report, headers in the app's language, shared through the system sheet ([`ReportExport.kt`](app/src/main/java/com/tinhcd/myesalesmanager/feature/report/ReportExport.kt)).
- **The supervisor's own location trace** during working hours, in a location-type foreground service that stops at midnight ([`TrackingService.kt`](app/src/main/java/com/tinhcd/myesalesmanager/core/location/TrackingService.kt)).
- **FCM push** for requests waiting for a decision; a tap opens the right approval list.
- **A Baseline Profile, measured on a budget phone:** generated by a UI Automator journey and shipped in the release build; on a Galaxy A06 it cut cold start by about 12% and the slowest frames of the first scroll by about 29% (P99 frame CPU time). Numbers and caveats under [Performance](#performance).
- **Release builds through R8** with resource shrinking: the APK went from **19.1 MB to 3.8 MB** when R8 was turned on (4.6 MB now, with Material 3 Adaptive and the screens added since), R8 keeping only the code and resources the app uses out of libraries such as the full Material icon set.
- **Typed navigation and a tablet layout.** Every destination is a `@Serializable` type ([`Destination.kt`](app/src/main/java/com/tinhcd/myesalesmanager/navigation/Destination.kt)), read back with `toRoute()`; the graph no longer depends on the order it is declared in, as it did when "plans/assign" had to come before "plans/{planId}". On a window 840 dp and wider (a tablet in landscape, an unfolded phone), team plans, routes and customer approvals open an item beside the list with Material 3 Adaptive's list-detail scaffold ([`ListDetail.kt`](app/src/main/java/com/tinhcd/myesalesmanager/core/ui/ListDetail.kt)); on a phone, as their own screens, as before. The detail ViewModels take their id through Hilt assisted injection, so one screen serves as a destination and as a pane. Android 16 ignores an app's orientation and size limits on screens that wide.
- Paging 3, skeleton screens, dark mode, Vietnamese/English inside the app, one runtime-permission flow, and an in-app "update available / update required" gate.

## Architecture

A single `:app` module, layered by package (plus `:baselineprofile`, the device journeys that generate the Baseline Profile and measure it):

```mermaid
flowchart LR
    feature["feature/*<br/>Compose screens + ViewModels"] --> domain["domain<br/>models, repository interfaces"]
    data["data<br/>Retrofit services, repositories,<br/>session, Hilt modules"] --> domain
    feature --> core["core<br/>design system, location,<br/>photo, permissions, paging"]
    data -- "HTTPS + user's JWT" --> fn["Supabase Edge Functions<br/>mgr-*"]
    fn --> pg[("PostgreSQL<br/>RLS + mgr_* functions")]
```

Splitting it into Gradle modules like the SFA app is on the roadmap.

## Tech stack

| Area | Libraries |
|---|---|
| Language & build | Kotlin 2.2, AGP 9.2, version catalog, KSP; compile/target SDK 37, min SDK 26 |
| UI | Jetpack Compose (BOM 2026.02), Material 3 and Material 3 Adaptive, Navigation Compose with typed routes, Coil 3, osmdroid |
| DI & async | Hilt, Coroutines, Flow |
| Data | Retrofit 3 + OkHttp 5 + kotlinx.serialization, Paging 3, supabase-kt (auth) |
| Device | Camera (system capture into a FileProvider), Fused Location, foreground service, FCM |
| Tests and quality | JUnit, MockK, Turbine, Robolectric (Compose UI), MockWebServer; detekt with ktlint and Compose rules; Kover; Roborazzi with ComposablePreviewScanner; Maestro |

## Tests and CI

- **365 JVM tests**:
  - **Repositories against a stand-in for the Edge Functions** (MockWebServer, Retrofit built as the app builds it): approvals, reports, quick ask, work plans, routes, Overview, EDAC coaching, work-with and in-store calls (stock count, an order taken for the rep, POSM, surveys, feedback), the manager's own day, outlets and targets. Each checks the request that goes out (path, query, body keys) and what the app makes of the reply, including errors and a dropped connection; writes with photos are checked to upload them first and to keep them on the phone when the server refuses. Replies are shaped after what the `mgr-*` functions return, so a renamed field on either side fails a test ([`FunctionServer.kt`](app/src/test/java/com/tinhcd/myesalesmanager/data/FunctionServer.kt)).
  - **ViewModels of the screens that decide something** (26 of the 44), with the repositories mocked and messages checked by resource id rather than wording ([`TestStrings.kt`](app/src/test/java/com/tinhcd/myesalesmanager/feature/TestStrings.kt)): the checks a form makes before it sends (a leave span that runs forwards, a POSM count and photo, feedback held to the server's own note and photo rules, every required EDAC criterion answered, a competitor survey answered for every pairing, a password that meets each rule), which call one dialog confirms depending on how it was opened (approve, refuse, cancel, or the manager's own plan sent up, done or called off), a route's call order moved one place at a time and an outlet's days saved in order, an order priced as the server will price it, one work-with call open at a time, photos replaced or deleted when abandoned, a slow answer for a filter just left not overwriting the new one, the Overview never past today and a wider filter letting go of the narrower ones, a coaching plan reopened rather than begun again, an optional update put off until a newer one appears, and each sign-in refusal said in the manager's words. Most of the 18 left load a list and filter it.
  - **Domain rules**, among them the 4-week route cycle, checked against values read from the database's own `mcl_week()`; the approval UI on Robolectric, paging and permission outcomes.
- **Screenshot tests** with Roborazzi, as in the SFA app: every `@Preview`, found by ComposablePreviewScanner, is drawn on Robolectric and compared with its picture in [`app/src/screenshots`](app/src/screenshots); sign-in, Overview, approvals and the team's plans also dark, in English and with the font at 200%, and the plans list at tablet size, 22 pictures in all ([`PreviewScreenshotTest.kt`](app/src/test/java/com/tinhcd/myesalesmanager/screenshots/PreviewScreenshotTest.kt)). The screens draw from their state alone, so a preview needs no ViewModel, only sample data fixed down to the date ([`PreviewSamples.kt`](app/src/main/java/com/tinhcd/myesalesmanager/feature/common/PreviewSamples.kt)). A changed screen fails CI until its picture is recorded again (a commit that says `[record screenshots]` in its message has CI draw them and skip the comparison for that push) by a workflow on Linux that commits it ([`screenshots.yml`](.github/workflows/screenshots.yml)); on Windows with Smart App Control, where Robolectric's native graphics will not load, the tests report themselves skipped.
- **Accessibility check** on every `@Preview`, composed on Robolectric: everything tappable must carry a label TalkBack can read and a touch area of at least 48 dp ([`PreviewAccessibilityTest.kt`](app/src/test/java/com/tinhcd/myesalesmanager/accessibility/PreviewAccessibilityTest.kt)). It found a switch with its words beside it rather than in it, a button that showed only a spinner while loading, a search field whose hint was drawn outside it, and a floating button whose name lived inside its own animation; all now say what they are. Section and screen titles are marked as headings, so a screen-reader user can jump between them. It reads the semantics tree only, so it runs on Windows too.
- **Contrast check** on every `@Preview`, light and dark, as in the SFA app: each piece of text must stand out from what is behind it by WCAG's AA measure, 4.5:1, or 3:1 for large text ([`PreviewContrastTest.kt`](app/src/test/java/com/tinhcd/myesalesmanager/accessibility/PreviewContrastTest.kt)). The palette fixes the SFA app's check led to are shared. On top of them it found percentage pills written in the figure tiles' fixed colours, which are 2.2:1 on the dark surface. Those colours were also the words of status pills and labels on screens with no preview to check, 59 places in all. All now take the theme's status colours.
- **Large text**, checked at 200%, the largest font Android offers, on a Galaxy A06. The menu tiles of the Tasks, Reports and Approvals tabs held one line of their titles ("Công việc …"), and the figure tiles' labels a word and a half. Now the tiles grow with their text and the labels wrap. The screens drawn in every variant are among the screenshots at 200% too.
- **End to end** with Maestro, on a real phone against the real backend and read only: open the app (signing in if there is no session), Overview, the team's work plans, the approvals menu and what is waiting ([`.maestro/check-the-team.yaml`](.maestro/check-the-team.yaml)). Labels match in either language; the tabs are found by test tags exposed as resource ids, since "Tasks" also names a screen. Passes on a Galaxy A06; run with `maestro test .maestro/check-the-team.yaml -e USERNAME=<supervisor> -e PASSWORD=<password>`. Not on CI yet: that needs an emulator and the backend's keys as secrets.
- **Static analysis**: detekt with ktlint's formatting rules and the [Compose rules](https://mrmans0n.github.io/compose-rules/) running inside it, configured as in the SFA app ([`config/detekt/detekt.yml`](config/detekt/detekt.yml)). The 325 findings that predate it, mostly long lines, are listed in `app/detekt-baseline.xml`; new code must be clean. The bug detekt found in the SFA app's repositories, a cancelled request reported as a failed one, was here too; the error mapping now rethrows cancellation ([`ErrorMappingTest`](app/src/test/java/com/tinhcd/myesalesmanager/data/repository/ErrorMappingTest.kt)).
- **Coverage** with Kover on every push: **44% of lines**, 64% of the data layer and 78% of the domain; the accessibility check composes every preview, so some of the Compose UI is run too. CI fails below 41% and prints the figure on the run (`./gradlew :app:koverHtmlReportUnit` for the report).
- **GitHub Actions** runs detekt, builds the debug APK, runs the unit tests with coverage, and Android Lint on each push and pull request, and turns a failure's root cause into annotations readable without signing in ([`.github/workflows/android.yml`](.github/workflows/android.yml)).
- **Releases from a tag**: pushing `v1.2.0` builds an App Bundle for Google Play and an APK, signed with the upload key kept in the repository's secrets and versioned from the tag (versionCode 10200, so each tag installs over the one before and the server's `manager_version_*` settings can name it). The workflow checks the signature is not the debug key, attaches both files to a draft GitHub release with the commits since the previous tag as notes, keeps R8's mapping file for reading crashes, and sends the APK to the testers on Firebase App Distribution. A missing secret stops the run rather than shipping a debug-signed build or one with no server; run by hand, it checks the secrets without publishing ([`.github/workflows/release.yml`](.github/workflows/release.yml)).
- The backend's SQL tests are in the SFA repository.

## Performance

Measured with Macrobenchmark ([`StartupBenchmark.kt`](baselineprofile/src/main/java/com/tinhcd/myesalesmanager/baselineprofile/StartupBenchmark.kt)) on a **Samsung Galaxy A06** (Android 16, 4 GB RAM), on battery. Release build through R8; cold start, signed in as a supervisor, opening on Overview and scrolling it; 10 launches per mode, both modes on the same build, back to back. *No compilation* is a fresh install before the phone has compiled anything; *Baseline Profile* is the same install with the shipped profile applied. The profile ([`baseline-prof.txt`](app/src/release/generated/baselineProfiles/baseline-prof.txt)) was generated by a UI Automator journey ([`BaselineProfileGenerator.kt`](baselineprofile/src/main/java/com/tinhcd/myesalesmanager/baselineprofile/BaselineProfileGenerator.kt)) against the non-minified release build, so it names real classes for R8 to rewrite.

| Median of 10 cold starts | No compilation | Baseline Profile | Change |
|---|---|---|---|
| Time to first frame (TTID) | 2,861 ms | 2,503 ms | −12.5% |
| Time to the team's figures (TTFD) | 4,060 ms | 3,631 ms | −10.6% |
| Frame CPU time, P50 | 16.5 ms | 13.1 ms | −21% |
| Frame CPU time, P95 | 70.4 ms | 57.5 ms | −18% |
| Frame CPU time, P99 | 281.7 ms | 200.3 ms | −29% |
| Frame overrun, P99 | 441 ms | 282 ms | −36% |

Read with care: both start times include the 1.2 s minimum splash, and the time to the team's figures includes a network round trip, so a slow call moves it; the slowest launch in each mode (7.4 s and 4.4 s to the first frame) was the first, before the phone's caches warmed. Overview reports itself fully drawn once the figures are on screen (`ReportDrawnWhen`), which is what TTFD times.

Run it: see the comment at the top of [`baselineprofile/build.gradle.kts`](baselineprofile/build.gradle.kts).

## Build and run

Requirements: Android Studio with JDK 21, and the backend from the [SFA repository](https://github.com/CDuyTinh/eSalesSFAV2#build-and-run) set up in a Supabase project of your own.

1. Create `local.properties` (it is gitignored):
   ```properties
   supabase.url=https://<project-ref>.supabase.co
   supabase.publishableKey=<publishable key>
   maps.apiKey=
   ```
2. Add `app/google-services.json` from a Firebase project of your own (for FCM).
3. Build: `./gradlew :app:assembleDebug`
4. Release: add the secrets listed at the top of [`release.yml`](.github/workflows/release.yml) to the repository (the keystore as base64, its passwords and alias, the Supabase URL and key, the Firebase config, optionally the Maps key and a Firebase service account), run the Release workflow by hand once to check them, then tag:
   ```bash
   git tag v1.0.0 && git push origin v1.0.0
   ```
   A local release build reads the same values from `local.properties` (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`); `-PreleaseVersion=1.0.0` sets its version.

## Roadmap

- Feature modules with convention plugins, as in the SFA app.
- More tests: the sign-in over supabase-kt.
- Realtime updates for the staff map and pending approvals (Supabase Realtime).
