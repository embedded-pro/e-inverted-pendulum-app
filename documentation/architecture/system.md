---
title: "System Architecture"
type: architecture
status: draft
version: 0.3.0
component: "system"
date: 2026-12-05
---

| Field     | Value               |
|-----------|---------------------|
| Title     | System Architecture |
| Type      | architecture        |
| Status    | draft               |
| Version   | 0.3.0               |
| Component | system              |
| Date      | 2026-12-05          |

> Architecture of the operator app for the e-inverted-pendulum robot. The app connects to one
> robot over Bluetooth Low Energy. It drives the robot, shows its telemetry and changes its tuning
> and calibration.

---

## Assumptions & Constraints

- The robot is a GATT server with one control service. The wire format is defined by the firmware:
  [BLE Service Design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/ble-service.md).
- The robot accepts one client at a time.
- Commanding writes need an encrypted link. Pairing is Just Works.
- The robot forgets its bonds on reset. The app pairs again after each reset.
- Loss of the link never disarms the robot. The app is not a safety function.
- The first deployment target is Android phones. The protocol and BLE logic must also build for iOS.

---

## System Overview

```mermaid
graph LR
    OP[Operator] --> UI[Android app UI]
    UI --> SH[Shared module]
    SH -->|BLE GATT| ROBOT[Robot control service]
    ROBOT -->|telemetry notifications| SH
```

The UI shows state and takes operator input. The shared module holds all protocol and link logic.
It has no platform UI code, so an iOS app can reuse it.

---

## Component Decomposition

```mermaid
graph TD
    subgraph androidApp
        SCREENS[Screens: connect, drive, tuning, calibration, fault]
    end
    subgraph shared
        PROTO[Protocol codec]
        LINK[Link manager]
        CMD[Motion command sender]
        TEL[Telemetry stream]
    end
    SCREENS --> LINK
    SCREENS --> CMD
    SCREENS --> TEL
    LINK --> PROTO
    CMD --> PROTO
    TEL --> PROTO
```

| Unit                  | Module     | Responsibility                                              |
|-----------------------|------------|-------------------------------------------------------------|
| Screens               | androidApp | Show robot state; take operator input                       |
| Protocol codec        | shared     | Encode requests and decode responses of each characteristic |
| Link manager          | shared     | Scan, connect, pair, negotiate the MTU, reconnect           |
| Motion command sender | shared     | Send setpoints at a fixed rate while the operator drives    |
| Telemetry stream      | shared     | Publish decoded telemetry samples to the UI                 |
| Bluetooth transport   | shared     | Android radio through Kable, plus Android bonding           |
| Demo transport        | shared     | A simulated robot beside the real ones in every scan        |

---

## Interfaces & Contracts

### Provided Interfaces

| Interface     | Direction | Purpose                         | Contract                                    |
|---------------|-----------|---------------------------------|---------------------------------------------|
| Robot session | Provided  | One connected robot, for the UI | Exposes mode, telemetry and command results |

### Required Interfaces

| Interface             | Direction | Purpose                          | Contract                                      |
|-----------------------|-----------|----------------------------------|-----------------------------------------------|
| Robot control service | Required  | GATT service on the robot        | As in the firmware BLE Service Design         |
| Platform BLE stack    | Required  | Scan, connect, bond, GATT access | Asynchronous; reports connection loss and MTU |

---

## Data Flow

```mermaid
sequenceDiagram
    participant UI as Screens
    participant SH as Shared module
    participant R as Robot
    UI->>SH: Connect
    SH->>R: Connect, pair, request MTU
    SH->>R: Enable telemetry notifications
    loop While driving
        UI->>SH: Joystick position
        SH->>R: Motion write
        R-->>SH: Telemetry notification
        SH-->>UI: Telemetry sample
    end
```

---

## Cross-Cutting Concerns

- **Errors**: each robot response carries a status. The app shows a refused command. It does not retry it.
- **Link loss**: the app shows the loss and reconnects. The robot keeps balancing in place.
- **Threading**: BLE callbacks never block the UI.

---

## Decisions

| # | Decision                    | Options                                             | Status                                                                                                                  |
|---|-----------------------------|-----------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------|
| 1 | Language and code sharing   | Android-only Kotlin; Kotlin Multiplatform; Flutter  | decided: Kotlin Multiplatform                                                                                           |
| 2 | Android UI toolkit          | Jetpack Compose; Android views                      | decided: Jetpack Compose                                                                                                |
| 3 | Distribution                | Google Play; side-loaded APK                        | decided: Google Play, production                                                                                        |
| 4 | Screen state and navigation | AndroidX ViewModel and Navigation Compose; own code | proposed: AndroidX ViewModel and Navigation Compose                                                                     |
| 5 | BLE library                 | Kable; Nordic BLE; Android framework only           | decided: Kable ([roadmap](../roadmap.md) decision 1); bonding through the Android framework, which Kable does not cover |
