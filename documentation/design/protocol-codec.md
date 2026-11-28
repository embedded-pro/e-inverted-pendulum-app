---
title: "Protocol Codec Design"
type: design
status: draft
version: 0.2.0
component: "protocol-codec"
date: 2026-11-28
---

| Field     | Value                 |
|-----------|-----------------------|
| Title     | Protocol Codec Design |
| Type      | design                |
| Status    | draft                 |
| Version   | 0.2.0                 |
| Component | protocol-codec        |
| Date      | 2026-11-28            |

> Turns robot messages into values and values into robot messages. It owns no link and no state, so
> every rule here is testable from bytes alone. The byte layouts belong to the firmware:
> [BLE Service Design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/ble-service.md),
> Part H and Part K. This document does not restate them.

---

## Responsibilities

- Encoding each request the app sends: motion setpoints, mode commands, tuning and calibration requests.
- Range-checking each value before it is encoded, so that a value the robot rejects is never sent.
- Decoding each value the robot sends: mode state, telemetry, tuning and calibration responses.
- Matching each response to the request that it answers.
- Reporting each malformed message as an error value, never as a failure of the app.
- Parsing the protocol version that the robot publishes, and deciding whether the app can talk to it.
- Telling the layers above which features the robot's protocol version supports.

---

## Component Details

### Part A — Pure translation

The codec is a set of stateless translations between bytes and values. It does not know about the
link, timing, retries or the user interface. The same bytes always give the same result. This keeps
each rule in one place and makes the full wire format testable without a robot.

Each characteristic has one encoder for what the app writes and one decoder for what the robot
returns. Request and response pairs on the tuning and calibration characteristics share one
description of the operation, so the encoder and decoder cannot disagree on it.

### Part B — Results, not failures

Every decode gives either a value or one error. An error is one of:

| Error            | Meaning                                                       |
|------------------|---------------------------------------------------------------|
| Too short        | The message ends before a field that its layout requires      |
| Too long         | Bytes remain after the last field of a fixed-size message     |
| Mismatched reply | The operation or index in a response is not the one requested |
| Bad text         | A name is not valid UTF-8                                     |
| Out of range     | A value to encode is outside the range the robot accepts      |
| Not a number     | A value to encode is not a finite number                      |
| Bad value        | A value outside a closed set: a signed axis or a wheel sign   |

The codec never throws for bad input from the robot. A link can deliver a truncated or stale frame
at any time; that must cost one dropped sample, not a crashed app.

### Part C — Ranges before the wire

The robot rejects an out-of-range setpoint instead of clamping it. The codec applies the same limits
first and refuses to encode a value outside them. A tuning write is checked against the range that
the parameter descriptor reported. The codec does not clamp: a silent clamp would make the operator
see one value and the robot receive another.

### Part D — Codes the app does not know

A newer firmware of the same major protocol version can add a mode, a fault cause or a status. The
codec decodes a code it does not know as *unknown* and keeps the raw number. The user interface can
then show "unknown fault (7)" instead of dropping the message.

A signed axis and a wheel sign are not codes. Their sets are closed: three axes with two directions,
and two signs. A value outside the set is corrupt, so the codec reports a bad value.
An axis map that uses one sensor axis twice is also a bad value.

Non-finite numbers in telemetry pass through unchanged. The robot reports an invalid estimate through
its fault cause; the user interface shows a non-finite reading as a dash.

### Part E — Protocol version

The robot publishes the standard Device Information service next to the robot control service:

| Field             | Content                                                      |
|-------------------|--------------------------------------------------------------|
| Software revision | Protocol version, as `MAJOR.MINOR` (for example `1.0`)       |
| Firmware revision | Firmware release version; shown to the operator, not checked |
| Manufacturer name | Shown to the operator                                        |
| Model number      | Shown to the operator                                        |

The protocol version changes only when the wire format changes:

- **Major** changes when a message changes in a way an older app cannot read: a field moves, a
  size changes, or a code changes meaning.
- **Minor** changes when the robot adds something an older app can ignore: a new code, a new
  operation, a new characteristic.

The app supports one major version and knows the minor version of each feature it uses:

| Robot version                       | Result                                                      |
|-------------------------------------|-------------------------------------------------------------|
| Same major, same or higher minor    | Compatible. Features the app does not know are ignored.     |
| Same major, lower minor             | Compatible. Features added after the robot's minor are off. |
| Different major                     | Incompatible. The app names the update that is needed.      |
| No Device Information service       | Incompatible. The robot firmware predates version control.  |
| Software revision not `MAJOR.MINOR` | Incompatible. The text is shown for diagnosis.              |

The check happens after the connection and before pairing. Reading the Device Information service
needs no encryption, so an incompatible robot never triggers the operator's pairing dialog. The app
writes no commanding characteristic until the check passes.

The first protocol version is `1.0`. It is the wire format of the BLE Service Design at version 0.4.0.

---

## Interfaces

### Provided

| Interface            | Purpose                                                        | Contract                                                             |
|----------------------|----------------------------------------------------------------|----------------------------------------------------------------------|
| Request encoding     | Bytes for each motion, mode, tuning and calibration request    | Refuses out-of-range and non-finite values; never clamps             |
| Response decoding    | Values from each mode, telemetry, tuning and calibration frame | Gives a value or one error from Part B; never throws                 |
| Reply matching       | Pairs a response with its pending request                      | A response with another operation or index is a mismatched reply     |
| Version check        | Compatibility of a robot from its Device Information values    | One of the results in Part E; pure function of the published text    |
| Feature availability | Whether a feature exists at the robot's protocol version       | Answered from the minor version where the app first used the feature |

### Required

| Interface                  | Purpose                                 | Contract                              |
|----------------------------|-----------------------------------------|---------------------------------------|
| Firmware wire format       | Byte layouts, codes and ranges          | BLE Service Design, Parts H and K     |
| Device Information service | Protocol version published by the robot | Software revision holds `MAJOR.MINOR` |

---

## Data Model

| Entity            | Field                                                       | Type / Unit                         | Notes                                       |
|-------------------|-------------------------------------------------------------|-------------------------------------|---------------------------------------------|
| Motion command    | velocity, yaw rate                                          | metres per second, radians/second   | Ranges from the firmware data model         |
| Mode command      | command                                                     | arm, disarm, clear fault, calibrate |                                             |
| Mode state        | mode, cause, last command, outcome                          | codes, or unknown with raw code     |                                             |
| Telemetry sample  | pitch, pitch rate, velocity, yaw rate, efforts, mode, cause | SI units; codes                     | One control iteration                       |
| Tuning reply      | operation, index, status, body                              | per operation                       | Body only when the status is accepted       |
| Calibration reply | operation, side, status, body                               | per operation                       | Read-all body holds every calibration value |
| Protocol version  | major, minor                                                | integers                            | From the software revision text             |
| Device identity   | firmware, manufacturer, model                               | text                                | Shown to the operator                       |

---

## State Machine

The codec has no state. The version check gates the session above it:

```mermaid
stateDiagram-v2
    [*] --> Unchecked
    Unchecked --> Compatible : Same major
    Unchecked --> Incompatible : Other major, missing service or bad text
    Compatible --> [*]
    Incompatible --> [*]
```

---

## Sequence Diagrams

```mermaid
sequenceDiagram
    participant App as Session
    participant Codec as Protocol codec
    participant Robot

    App->>Robot: Connect
    App->>Robot: Read Device Information
    Robot-->>App: Software revision, firmware revision
    App->>Codec: Check version
    alt Compatible
        Codec-->>App: Compatible, feature set
        App->>Robot: Pair, then subscribe and command
    else Incompatible
        Codec-->>App: Incompatible, reason
        App->>Robot: Disconnect
    end
```

---

## Block Diagram

```mermaid
graph LR
    REQ[Requests from the session] --> RC[Range check]
    RC --> ENC[Encoders]
    ENC --> OUT[Bytes to the robot]
    IN[Bytes from the robot] --> DEC[Decoders]
    DEC --> MATCH[Reply matching]
    MATCH --> VAL[Values or errors to the session]
    DIS[Device Information text] --> VER[Version check]
    VER --> FEAT[Feature availability]
```

---

## Constraints & Limitations

| Constraint          | Value / Description                                                                                                                                                                 |
|---------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Firmware dependency | The robot publishes no Device Information service yet ([firmware #104](https://github.com/embedded-pro/e-inverted-pendulum/issues/104)); until it does, every robot is incompatible |
| Field widths        | Counts, indexes and name lengths are one unsigned byte, as the firmware sends them; its design does not yet state this                                                              |
| Text                | Names are UTF-8; the firmware limits their length                                                                                                                                   |
| Numbers             | IEEE 754 single precision, little-endian                                                                                                                                            |
| One major version   | The app talks to one major protocol version; supporting two needs two decoders                                                                                                      |

---

## Decisions

| # | Decision                                     | Options                                                  | Status                                                  |
|---|----------------------------------------------|----------------------------------------------------------|---------------------------------------------------------|
| 1 | Where the protocol version lives             | Device Information software revision; own characteristic | proposed: Device Information                            |
| 2 | Version format                               | `MAJOR.MINOR`; semantic version with patch               | proposed: `MAJOR.MINOR`; a patch never changes the wire |
| 3 | Robot without the Device Information service | Refuse; allow with a warning                             | proposed: refuse                                        |
| 4 | Out-of-range values                          | Refuse to encode; clamp                                  | proposed: refuse, as the robot does                     |
| 5 | Unknown codes                                | Error; unknown value with the raw code                   | proposed: unknown value                                 |
