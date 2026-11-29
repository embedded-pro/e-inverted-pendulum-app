# e-inverted-pendulum-app

Operator app for the [e-inverted-pendulum](https://github.com/embedded-pro/e-inverted-pendulum) robot.
It connects over Bluetooth Low Energy to drive the robot, show live telemetry, and change tuning and calibration.

Kotlin Multiplatform. Android (Jetpack Compose) is the first target. The `shared` module also builds for iOS.

## Layout

| Path             | Content                                                                             |
|------------------|-------------------------------------------------------------------------------------|
| `shared/`        | Protocol codec and BLE link logic (`commonMain`), with tests                        |
| `androidApp/`    | Android application: Compose UI and Android wiring                                  |
| `documentation/` | `architecture/`, `design/`, `theory/`, `verification_and_validation/`, `templates/` |
| `gradle/`        | Version catalog (`libs.versions.toml`) and the Gradle wrapper                       |
| `store/play/`    | Google Play listing: texts, graphics, privacy policy and Console answers            |
| `AGENTS.md`      | Rules for people and AI agents                                                      |
| `.devcontainer/` | Development container: JDK 21 and the Android SDK                                   |

Architecture: [documentation/architecture/system.md](documentation/architecture/system.md).
The BLE wire format belongs to the firmware:
[BLE Service Design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/ble-service.md).

## Build

Prerequisites: JDK 21 and the Android SDK. Android Studio provides both.
Or open the repository in the dev container (VS Code: *Dev Containers: Reopen in Container*).

The container has no emulator and no USB access. To run the app on a phone from the container,
enable *Wireless debugging* on the phone, then run `adb pair <ip>:<port>` and `adb connect <ip>:<port>`.
iOS builds need macOS and Xcode; they do not run in the container.

```bash
./gradlew build                          # compile, unit tests, ktlint, Android lint
./gradlew koverXmlReport                 # coverage
./gradlew ktlintFormat                   # fix formatting
./gradlew :androidApp:installDebug       # install on a connected phone
./gradlew :shared:iosSimulatorArm64Test  # macOS only
```

## Continuous integration

| Workflow                 | Runs on            | Does                                                      |
|--------------------------|--------------------|-----------------------------------------------------------|
| Continuous Integration   | push, pull request | Android build, tests, lint; shared tests on iOS simulator |
| Linting & Formatting     | push, pull request | MegaLinter on YAML, Markdown, JSON, XML, actions          |
| Static Analysis          | push, pull request | SonarCloud with Kover coverage                            |
| Documentation Validation | documentation      | Front matter and structure of documents                   |
| Create Release           | push to `main`     | release-please; on release: signed build, Google Play     |

Use Conventional Commits (`feat:`, `fix:`, `feat!:`). release-please opens a release PR. Merging it tags the release.
The tag then starts these jobs:

1. Build a signed AAB and APK.
2. Attach the AAB, APK and R8 mapping to the GitHub release.
3. Publish the AAB to the Google Play **production** track.

`versionName` comes from `gradle.properties`. `versionCode` is `major·1 000 000 + minor·1 000 + patch + 1`.

## Google Play setup (once)

The Play API cannot create an app. Do these steps before the first release:

1. Create the app in the Play Console with package `io.github.embeddedpro.pendulum`.
2. Enable Play App Signing. Upload the first AAB by hand, from the release workflow artifact or a local `bundleRelease`.
3. Create a service account in Google Cloud. Enable the Google Play Android Developer API.
   In the Play Console, invite the service account under *Users and permissions*. Give it release rights for this app.
4. Create the `google-play` environment in the repository settings. Add these secrets:

| Secret                      | Value                    |
|-----------------------------|--------------------------|
| `ANDROID_KEYSTORE_BASE64`   | `base64 -w0 upload.jks`  |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password        |
| `ANDROID_KEY_ALIAS`         | Upload key alias         |
| `ANDROID_KEY_PASSWORD`      | Upload key password      |
| `PLAY_SERVICE_ACCOUNT_JSON` | Service account JSON key |

Repository-level: `SONAR_TOKEN`, variable `FOREST_RELEASER_APP_ID`, secret `FOREST_RELEASER_APP_PRIVATE_KEY`.

A new personal developer account must run a closed test before Google allows production.
Until then, the production upload fails.

## License

[Apache License 2.0](LICENSE).
