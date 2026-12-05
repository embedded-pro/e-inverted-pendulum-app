---
title: "Demo Transport Design"
type: design
status: draft
version: 0.2.0
component: "demo-transport"
date: 2026-12-05
---

| Field     | Value                 |
|-----------|-----------------------|
| Title     | Demo Transport Design |
| Type      | design                |
| Status    | draft                 |
| Version   | 0.2.0                 |
| Component | demo-transport        |
| Date      | 2026-12-05            |

> A simulated robot behind the transport interface of the [link manager](link-manager.md). Every
> screen works with it and no robot: on a phone, in a store review, and in user interface tests. It
> speaks the robot's wire format, so the link manager, the [robot session](robot-session.md) and the
> [protocol codec](protocol-codec.md) run unchanged above it. It is a stand-in, not a physics model.

---

## Responsibilities

- Advertising one demo robot while a scan runs.
- Accepting a connection, publishing the Device Information values, pairing, and agreeing an MTU.
- Keeping a mode and following mode commands with the robot's accept and refuse rules.
- Following motion setpoints, with the robot's command timeout and decay.
- Sending telemetry notifications at a fixed rate.
- Answering tuning requests from a fixed set of strategies and parameters.
- Answering calibration requests from a set of values it keeps for the link.
- Refusing tuning and calibration changes while armed, as the robot does.

---

## Component Details

### Part A — Discovery and connection

While a scan for the robot control service runs, the demo advertises one robot named *Pendulum demo*
every 500 ms with a fixed strength. A connect to its address succeeds after 300 ms. The Device
Information service holds the protocol version that the app supports, the manufacturer *embedded-pro*
and the model *Demo*. Pairing succeeds after 300 ms. The MTU is the smaller of the request and 247
bytes. A disconnect from the app ends the link at once; the demo never drops the link by itself.

### Part B — Mode

The demo starts in *idle*. It follows the robot's rules for each command:

| Command     | Accepted in | Then                           |
|-------------|-------------|--------------------------------|
| Arm         | idle        | armed                          |
| Disarm      | armed       | idle                           |
| Calibrate   | idle        | calibrating for 2 s, then idle |
| Clear fault | fault       | idle                           |

Any other command in any other mode is refused, and the mode does not change. As on the robot, the
command and its outcome are recorded at once, and the readable mode value changes on the next 40 ms
tick. A mode notification goes out when the mode, the cause, or the last command and outcome change.

While armed, a velocity setpoint at the robot's full range held for 5 s makes the demo fall: the mode
becomes *fault* with the cause *fall*. This gives the fault screens a way to show a real fault.

### Part C — Motion and telemetry

The demo keeps the latest motion setpoints. As on the robot, 500 ms without a motion value starts a
decay to zero at 0.5 m/s² and 1.6 rad/s². Setpoints count only while armed.

Every 50 ms the demo sends one telemetry notification:

- **Armed:** velocity and yaw rate follow the setpoints with a 0.3 s lag. Pitch leans with the
  acceleration and has a small sway. Efforts follow the pitch and the yaw rate, inside −1 to 1.
- **Not armed:** velocity, yaw rate and efforts are zero, and pitch rests at the upright offset.

### Part D — Tuning

The demo has two strategies, *Cascaded PID* and *LQR*, each with three parameters, a range and a
start value. It describes them one index at a time, as the robot does. While armed, a select or a write
is refused; a refused write returns the value the demo holds. A write inside the range is accepted
and kept for the link. Values return to their start values on the next connection.

### Part E — Calibration

The demo keeps one set of calibration values for the link, with plausible start values. A read-all
returns them. While armed, every change is refused with the armed status. Otherwise a change inside
the codec's rules is accepted and kept. Capture upright sets the upright offset to the present pitch.

---

## Interfaces

### Provided

| Interface | Purpose                    | Contract                                                         |
|-----------|----------------------------|------------------------------------------------------------------|
| Transport | The radio, for the link    | [Link manager design](link-manager.md); always available         |
| Wire data | Every robot characteristic | [Protocol codec design](protocol-codec.md) and the robot's rules |

### Required

| Interface      | Purpose                         | Contract                        |
|----------------|---------------------------------|---------------------------------|
| Timebase       | Advertising, ticks, timeouts    | Monotonic; replaceable in tests |
| Protocol codec | The robot's identifiers, ranges | One source for each constant    |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Armed : Arm
    Armed --> Idle : Disarm
    Idle --> Calibrating : Calibrate
    Calibrating --> Idle : 2 s elapsed
    Armed --> Fault : Full velocity for 5 s
    Fault --> Idle : Clear fault
```

---

## Constraints & Limitations

| Constraint      | Value / Description                                                                  |
|-----------------|--------------------------------------------------------------------------------------|
| Behaviour       | A stand-in for the screens; its pitch and efforts are not a model of the robot       |
| Link loss       | The demo never loses the link by itself; reconnect is tested on the robot (step 6.2) |
| Bonds           | Pairing always succeeds; a stale bond cannot be shown                                |
| Telemetry       | 20 Hz is the demo's rate, not a figure for the robot                                 |
| Capture upright | At rest the demo's pitch is the upright offset, so a capture keeps the offset        |

---

## Decisions

| # | Decision            | Options                                                              | Status                                       |
|---|---------------------|----------------------------------------------------------------------|----------------------------------------------|
| 1 | Demo in release     | Debug only; also in release                                          | decided in the roadmap: also release         |
| 2 | Where the demo runs | Shared module; Android only                                          | proposed: shared, so iOS reuses it           |
| 3 | Fault trigger       | None; full velocity for 5 s while armed                              | proposed: full velocity for 5 s              |
| 4 | Choice of transport | Demo until the real transport; a user setting; demo beside the radio | decided: demo beside the radio in every scan |
