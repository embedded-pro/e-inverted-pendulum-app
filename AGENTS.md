# e-inverted-pendulum-app — Agent Rules

Canonical rules for people, Claude, Copilot and sub-agents. *Exceptions* records an approved deviation.

## Behaviour

- **Be as terse as possible.** No preamble, summary or narration. Report file paths and pass/fail.
- Everything you write — code, docs, agent files, PR text — uses the fewest words that stay unambiguous.
- Prose (docs, comments, agent files, commit and PR text) follows ASD-STE100 Simplified Technical English:
  one word, one meaning; active voice; one instruction per sentence; sentences ≤ 20 words (procedures) or ≤ 25 (descriptions).
- Ambiguous request: ask. Clear request: act.
- Do only what was asked. No unrelated refactors, no extra features.
- Batch reads, don't re-read, prefer targeted edits.
- Add a deviation to *Exceptions* only when the user approves it.

## Workflow

1. Multi-file or architectural change: update the design document first. Get approval before you write code.
2. Read *Domain* and *Build*. Read each `.github/instructions/*.instructions.md` whose `applyTo` matches a file you change.
3. Find the nearest existing pattern. Follow it.
4. Per behaviour: write a failing test, write the minimum code that passes it, refactor with all tests green.
5. Register each new module in `settings.gradle.kts`. Add each new dependency to `gradle/libs.versions.toml`.
6. Update the documentation for each behavioural change.
7. Run the *Build* commands until build and tests pass. Never disable, skip or weaken a test to get green.
8. Non-trivial change: run the `reviewer` agent, or ask the user to run it. Fix each CRITICAL and WARNING finding.
9. Report changed files, build pass/fail, test pass/fail.
10. Commit titles are Conventional Commits (`feat:`, `fix:`, `feat!:`, `chore:`). release-please reads them.

## Domain

- Operator app for the e-inverted-pendulum robot: drive, telemetry, tuning and calibration over BLE.
- Kotlin Multiplatform. Android is the first target. An iOS app reuses `shared/` later.
- Architecture: `documentation/architecture/system.md`.
- Wire format: `documentation/design/ble-service.md` in embedded-pro/e-inverted-pendulum.
  Link to it; never restate it. A protocol change starts in the firmware repository.
- `shared/` — protocol codec and BLE link logic. `commonMain` holds no platform code.
  Platform code goes in `androidMain` / `iosMain` behind an interface from `commonMain`.
- `androidApp/` — Jetpack Compose UI and Android wiring only. No protocol logic.
- Package root `io.github.embeddedpro.pendulum`. Application ID `io.github.embeddedpro.pendulum`:
  never change it, Google Play binds the app to it.
- Versions: `gradle/libs.versions.toml` only. `version` in `gradle.properties` belongs to release-please.
- The app is not a safety function. Loss of the link never disarms the robot; the UI shows the loss.

## Architecture & dependencies

- Dependencies point inward: UI → state holders → domain → protocol. Never the reverse.
- Depend on interfaces at seams (BLE stack, clock, storage). The concrete type comes from the platform module.
- Constructor injection. No service locator, no global mutable state, no `object` with state.
- One responsibility per class. Split a class that needs "and" to describe it.
- Compose: screens are stateless and take state plus event lambdas. A ViewModel owns the state.
  State flows down as an immutable `StateFlow`; events flow up.

## Concurrency

- Coroutines and `Flow` for asynchronous work. No callbacks in public APIs, no `Thread`, no `runBlocking` in production code.
- Never block the main thread. BLE and I/O run on an injected `CoroutineDispatcher`.
- Structured concurrency: every coroutine has an owner scope. No `GlobalScope`.
- `StateFlow` / `SharedFlow` for state shared by many consumers; cold `Flow` for one consumer.

## Errors

- Expected failures are values: a sealed result type or a nullable return. Throw only for programming errors.
- `require` / `check` for preconditions. Never swallow an exception. Always rethrow `CancellationException`.
- No `!!`. No `lateinit` outside framework entry points.
- Each robot response carries a status. Show a refused command; do not retry it.

## Clean code & style

- ktlint (`.editorconfig`, `ktlint_official`) is authoritative. `./gradlew ktlintFormat` fixes most findings.
- Names reveal intent. PascalCase types, camelCase functions and properties, UPPER_SNAKE_CASE constants.
  No `I` prefix; implementations end in `Impl` only when no better name exists.
- Functions ≤ 30 lines (hard limit 50). One level of abstraction per function. ≤ 4 parameters; group more in a type.
- `val` over `var`; read-only collections in public APIs; `data class` for values; `value class` for units.
- Sealed types and exhaustive `when` for states and commands. No `else` branch on a sealed type.
- No magic numbers: name each protocol constant once, in the codec.
- Smallest visibility that works: `private`, then `internal`, then public.
- Comments: non-obvious *why* only, one line. KDoc on the public API of `shared/`.
  No `TODO`/`FIXME`, commented-out code, or restating the code. Fix or delete a comment the change makes stale.
- No dead code, no unused parameters, no suppressed warning without a one-line reason.

## Testing

- `kotlin.test` in `commonTest` for shared logic; it runs on the JVM and on iOS.
- One behaviour per test. The test name states the behaviour.
- Arrange–act–assert. No loops or branches in a test.
- Hand-written fakes over mocking frameworks. A fake lives next to the tests that use it.
- `kotlinx-coroutines-test` (`runTest`, injected test dispatcher) for coroutines. No real-time waits.
- Floating point: `assertEquals(expected, actual, absoluteTolerance)` with an explicit tolerance.
- Each codec message has an encode test and a decode test against the bytes of the firmware wire format.

## Android

- Request a runtime permission at the point of use. Explain a denied permission in the UI.
- Survive configuration change and process death: state that matters lives in the ViewModel or saved state.
- Strings, colours and dimensions in resources. No hard-coded user-facing text.
- Release builds use R8. Add a keep rule only with a one-line reason.
- Never log secrets, keys or the full BLE address in a release build.

## Security

- No secrets in the repository. Signing keys and the Play service account come from CI secrets only.
- Never add `.jks`, `.keystore` or service account files; `.gitignore` excludes them.

## Documentation

- Update docs before or with any behavioural change.
- One fact, one place: link, never restate.
- Visuals: Mermaid or ASCII.
- Put each document in the folder for its kind: `theory/` (physics, mathematics, algorithms),
  `architecture/` (structure and deployment), `design/` (one component each),
  `verification_and_validation/` (test plans, test design, requirements).
- A test strategy or test plan is never a design document.
- Every document starts with front matter: `title`, `type`, `status`, `version`, `date`.
  Start one from `documentation/templates/`.
- A design document describes the component: responsibilities, behaviour, interfaces, states, limits.
  It names no class, function or file.
- Only an architecture document names the platform, framework or library.
- A design document opens with `## Responsibilities`: one list of what the component does.
  No "not responsible for" list. Put boundaries in *Interfaces* (Required).
- No "Open Questions" section. Open an issue and link it. Put a known limitation in *Constraints & Limitations*.

## Build

```bash
./gradlew build                           # compile, unit tests, ktlint, Android lint
./gradlew koverXmlReport                  # coverage
./gradlew ktlintFormat                    # fix formatting
./gradlew :shared:iosSimulatorArm64Test   # macOS only
```

Needs JDK 21 and the Android SDK (`ANDROID_HOME` or `local.properties`). The dev container in `.devcontainer/` has both.

## Exceptions

None.
