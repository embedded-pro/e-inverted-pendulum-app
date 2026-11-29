---
title: "Roadmap"
type: roadmap
status: draft
version: 0.6.0
component: "system"
date: 2026-11-29
---

| Field     | Value      |
|-----------|------------|
| Title     | Roadmap    |
| Type      | roadmap    |
| Status    | draft      |
| Version   | 0.6.0      |
| Component | system     |
| Date      | 2026-11-29 |

> The path from the scaffold to an operator app on Google Play. One step is one pull request.
> Each step builds and passes its tests alone. Update this page when a step changes state.

---

## Milestones

| #  | Milestone      | State   | Result                                                      |
|----|----------------|---------|-------------------------------------------------------------|
| M1 | Scaffold       | done    | Build, CI, release workflow, dev container, agent rules     |
| M2 | Protocol codec | done    | Every characteristic encoded and decoded in `shared/`       |
| M3 | BLE link       | current | Scan, connect, pair, MTU and reconnect behind one interface |
| M4 | Robot session  | done    | Mode, telemetry, motion, tuning and calibration as flows    |
| M5 | Android UI     | done    | The five mockup screens, usable with the demo robot         |
| M6 | First release  | current | v0.1.0 on Google Play                                       |
| M7 | iOS app        | later   | SwiftUI app on the same `shared/` module                    |

```mermaid
flowchart LR
    M1[M1 Scaffold] --> M2[M2 Protocol codec]
    M2 --> M3[M3 BLE link]
    M3 --> M4[M4 Robot session]
    M4 --> M5[M5 Android UI]
    M5 --> M6[M6 First release]
    M6 --> M7[M7 iOS app]
```

M2 and the fake transport of M3 need no robot. A robot is needed from step 3.4.

---

## Layers

```mermaid
graph TD
    UI[Screens and ViewModels, androidApp] --> SES[Robot session, shared]
    SES --> LINK[Link manager, shared]
    SES --> CODEC[Protocol codec, shared]
    LINK --> TR[BLE transport interface, shared]
    TR --> KABLE[Kable transport, shared]
    TR -. tests .-> FAKE[Fake transport, shared tests]
```

Every layer above the transport is tested on the host against the fake transport.

---

## M2 — Protocol codec

Pure functions in `commonMain`. No BLE, no coroutines. Wire format:
[BLE Service Design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/ble-service.md).

| Step | Change                                                                              | Exit condition                                    |
|------|-------------------------------------------------------------------------------------|---------------------------------------------------|
| 2.1  | Design document `design/protocol-codec.md`                                          | Approved                                          |
| 2.2  | Little-endian float32 reader and writer; motion command encoder with range check    | Encode tests at −1, 0, +1 m/s and ±1.6 rad/s      |
| 2.3  | Mode: command byte encoder; mode, cause, last command and outcome decoder           | Decode test for every code in the firmware tables |
| 2.4  | Telemetry decoder: six float32 values, mode and cause                               | Decode test against a captured 26-byte frame      |
| 2.5  | Tuning: four request encoders; responses with status, names and ranges              | Tests for each status, including MTU too small    |
| 2.6  | Calibration: eight request encoders; read-all decoder (27 bytes)                    | Tests for each status and each signed axis        |
| 2.7  | Protocol version check and feature availability from the Device Information service | Test for each row of the compatibility table      |

A short or malformed frame decodes to an error value, never to an exception.

## M3 — BLE link

| Step | Change                                                                                                  | Exit condition                                         |
|------|---------------------------------------------------------------------------------------------------------|--------------------------------------------------------|
| 3.1  | Design document `design/link-manager.md`: states, reconnect, MTU and pairing rules                      | Approved                                               |
| 3.2  | Transport interface in `commonMain` and a fake transport for tests                                      | Fake replays scripted notifications and failures       |
| 3.3  | Link manager state machine on the fake: scan, connect, version check, pair, MTU, reconnect              | Host tests for every state transition                  |
| 3.3b | Link manager data path: notifications, writes, latest-value-wins motion                                 | Host test: a newer motion value replaces a waiting one |
| 3.4  | Kable transport; Android bonding and permission hooks in `androidMain`. Deferred until on-robot testing | Connects to the robot; MTU ≥ 33 bytes reported         |
| 3.5  | Request queue for tuning and calibration: one request at a time, timeout, no retry                      | Host test: a second request waits for the first reply  |

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Scanning : Scan
    Scanning --> Connecting : Robot chosen
    Connecting --> Checking : Connected
    Checking --> Pairing : Compatible
    Checking --> Idle : Incompatible
    Pairing --> Negotiating : Encrypted
    Negotiating --> Ready : MTU agreed
    Ready --> Reconnecting : Link lost
    Reconnecting --> Connecting : Robot advertises
    Reconnecting --> Idle : Operator stops
    Ready --> Idle : Operator disconnects
```

## M4 — Robot session

| Step | Change                                                                                | Exit condition                                        |
|------|---------------------------------------------------------------------------------------|-------------------------------------------------------|
| 4.1  | Design document `design/robot-session.md`                                             | Approved                                              |
| 4.2  | Session state: mode, latched cause, link state and telemetry as `StateFlow`           | Host tests with the fake transport                    |
| 4.3  | Mode commands with outcome: arm, disarm, clear fault, calibrate                       | A refused command reports `Refused`; no retry         |
| 4.4  | Motion sender: 20 Hz while the operator drives; ramp to zero on release; then silence | Virtual-time test of rate, ramp and link loss         |
| 4.5  | Tuning service: strategy list, select, parameter descriptor, write                    | Write outside the range is rejected before it is sent |
| 4.6  | Calibration service: read all, set each value or group, capture upright               | A refused change while armed reports the status       |

## M5 — Android UI

Screens follow the mockup (artifact `Pendulum BLE App`). Each screen is stateless; a ViewModel owns its state.

| Step | Change                                                                            | Exit condition                                  |
|------|-----------------------------------------------------------------------------------|-------------------------------------------------|
| 5.1  | App shell: theme, navigation, manual dependency wiring, Bluetooth permission flow | Denied permission shows an explanation          |
| 5.2  | Demo transport: a simulated robot behind the transport interface                  | All screens usable without a robot              |
| 5.3  | Connect screen: scan list, pairing state, link details                            | Compose UI test with the demo transport         |
| 5.4  | Drive screen: pitch gauge, telemetry, effort bars, joystick, hold-to-arm, disarm  | Joystick maps to ±1 m/s and ±1.6 rad/s; UI test |
| 5.5  | Tuning screen: strategy switch, parameter sliders from the descriptor             | Controls disabled while ARMED                   |
| 5.6  | Calibration screen: axis map, stillness, upright capture, signs, geometry         | Banner asks for Calibrate after a bias reset    |
| 5.7  | Fault and link-loss states on every screen                                        | Latched cause and Clear fault; reconnect banner |

## M6 — First release

| Step | Change                                                                           | Exit condition                       |
|------|----------------------------------------------------------------------------------|--------------------------------------|
| 6.1  | Test plan `verification_and_validation/test-plan.md`: on-robot checks per screen | Plan approved                        |
| 6.2  | Run the test plan on the robot; fix each finding                                 | Every check passes                   |
| 6.3  | Play listing: privacy policy, data safety form, screenshots, store icon          | Listing complete in the Play Console |
| 6.4  | First manual upload and closed test (see *Constraints*)                          | Google allows production access      |
| 6.5  | Merge the release PR v0.1.0                                                      | Workflow publishes to production     |

## M7 — iOS app

Later. Needs macOS: `iosMain` bonding hooks, an Xcode project, a SwiftUI app on `shared/`, and App Store signing.

---

## Decisions

| # | Decision                    | Options                                      | Proposal                                   |
|---|-----------------------------|----------------------------------------------|--------------------------------------------|
| 1 | BLE library                 | Kable (multiplatform); Nordic (Android only) | Kable: one transport for Android and iOS   |
| 2 | Dependency injection        | Manual constructor wiring; Koin              | Manual: few objects, no framework          |
| 3 | Motion write rate           | 10 Hz; 20 Hz                                 | 20 Hz: 10 writes inside the 500 ms timeout |
| 4 | Arm gesture                 | Tap; hold for 1 s                            | Hold for 1 s: no arm on a stray touch      |
| 5 | Demo mode in release builds | Debug only; also in release                  | Also in release: Play review has no robot  |

---

## Constraints

- The robot must publish its protocol version in the Device Information service
  ([protocol codec](design/protocol-codec.md), Part E). This is a firmware change, needed before step 3.4:
  [e-inverted-pendulum#104](https://github.com/embedded-pro/e-inverted-pendulum/issues/104).
- A new personal Play developer account must run a closed test before production.
  Until then, the release workflow's production upload fails.
- Commanding characteristics need an encrypted link. Android shows its own pairing dialog on the first
  encrypted write; the app cannot hide it.
- The robot forgets bonds on reset. Android keeps a stale bond, and the next encryption can fail.
  Step 3.4 must detect this, remove the stale bond and pair again.

---

## Corner cases

| Case                                             | Risk   | Treatment                                                        |
|--------------------------------------------------|--------|------------------------------------------------------------------|
| App goes to background while the operator drives | high   | Motion sender stops at once; the robot decays to zero by timeout |
| Link drops while the joystick is held            | medium | Sender stops; UI shows link loss; joystick resets on reconnect   |
| Stale bond after a robot reset                   | medium | Remove the bond and pair again; on-robot test in 6.2             |
| MTU stays at 23 bytes                            | medium | Show "MTU too small"; telemetry and tuning disabled              |
| Tuning reply never arrives                       | low    | Request times out; UI shows an error; no retry                   |
