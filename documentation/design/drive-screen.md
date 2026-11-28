---
title: "Drive Screen Design"
type: design
status: draft
version: 0.1.0
component: "drive-screen"
date: 2026-11-28
---

| Field     | Value               |
|-----------|---------------------|
| Title     | Drive Screen Design |
| Type      | design              |
| Status    | draft               |
| Version   | 0.1.0               |
| Component | drive-screen        |
| Date      | 2026-11-28          |

> The screen where the operator arms the robot, drives it and watches its balance. It shows the
> [robot session](robot-session.md)'s state and turns gestures into session calls. The robot's
> safety supervisor decides what is allowed; the screen shows its decision.

---

## Responsibilities

- Showing the robot's mode and the outcome of the last mode command.
- Arming the robot after the operator holds the arm control for 1 s, and disarming it on one tap.
- Turning the joystick position into forward velocity and yaw rate setpoints.
- Releasing the setpoints when the operator lets go of the joystick.
- Showing pitch on a gauge, and velocity, yaw rate and pitch rate as numbers.
- Showing the left and right motor efforts as bars.

---

## Component Details

### Part A — Mode and arming

The screen shows the robot's mode: initialising, calibrating, idle, armed or fault. In idle, the arm
control is shown. The operator holds it for 1 s; a ring fills while they hold. Letting go before 1 s
sends nothing. After 1 s the screen sends arm once and shows the outcome: accepted, refused, unknown
or a link error. A refusal names the mode the robot was in. The screen never sends arm again by
itself.

In armed, the disarm control is shown. One tap sends disarm, because stopping must be easy. The
outcome is shown the same way.

In the other modes, no arm or disarm control is shown. Fault handling is step 5.7; calibration has
its own screen.

### Part B — Joystick

The joystick is usable only when the robot is armed and motion is usable. Otherwise it is shown
disabled.

| Stick          | Setpoint                                                    |
|----------------|-------------------------------------------------------------|
| Up and down    | Forward velocity; full up is +1 m/s, full down is −1 m/s    |
| Left and right | Yaw rate; full left is +1.6 rad/s, full right is −1.6 rad/s |

Positive yaw rate turns the robot to the left, seen from above. Near the centre, a dead zone of 5 %
of the stick's reach gives zero, so a resting thumb does not drive. Beyond it the setpoint grows in
proportion to the distance out to the edge. The stick position is held inside its circle.

Each move of the thumb sends the new setpoints to the session, which sends them at its own rate. When
the thumb lifts, the knob returns to the centre and the screen releases the setpoints; the session
ramps them to zero ([robot session](robot-session.md), Part D). After the link drops or the app
leaves the foreground, the knob returns to the centre, and a new touch is needed.

### Part C — Telemetry

The latest telemetry sample fills the screen:

- **Pitch gauge:** a dial from −30° to +30°, with upright at the top. Pitch is shown in degrees.
- **Numbers:** velocity in m/s, yaw rate in rad/s, and pitch rate in °/s, each with one decimal.
- **Effort bars:** one bar for each motor, from −100 % to +100 %, filling from the centre.

When the session has no sample, the gauge, the numbers and the bars show *no telemetry*. When
telemetry is not usable, the screen says why, as the connect screen's link details do.

---

## Interfaces

### Provided

| Interface    | Purpose                               | Contract                                             |
|--------------|---------------------------------------|------------------------------------------------------|
| Drive screen | Arm, disarm, drive, watch the balance | Arm only after a 1 s hold; joystick only while armed |

### Required

| Interface     | Purpose                                        | Contract                                 |
|---------------|------------------------------------------------|------------------------------------------|
| Robot session | State, mode commands, drive and release        | [Robot session design](robot-session.md) |
| App shell     | Link indicator; screens that need a ready link | [App shell design](app-shell.md), Part B |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Holding : Operator presses arm
    Holding --> Idle : Released before 1 s
    Holding --> Arming : 1 s held, arm sent
    Arming --> Armed : Accepted
    Arming --> Idle : Refused, unknown or error, shown
    Armed --> Driving : Thumb on the joystick
    Driving --> Armed : Thumb lifted, release sent
    Armed --> Disarming : Disarm tapped
    Disarming --> Idle : Accepted
```

---

## Constraints & Limitations

| Constraint    | Value / Description                                                      |
|---------------|--------------------------------------------------------------------------|
| Yaw direction | Positive turns left; check against the robot in the test plan (step 6.1) |
| Gauge range   | ±30°; a larger pitch shows at the end of the dial                        |
| Telemetry age | The screen shows the latest sample; it cannot tell how old the sample is |
| Haptics       | None in this step                                                        |

---

## Decisions

| # | Decision           | Options                          | Status                       |
|---|--------------------|----------------------------------|------------------------------|
| 1 | Arm gesture        | Tap; hold for 1 s                | decided in the roadmap: hold |
| 2 | Disarm gesture     | Hold; one tap                    | proposed: one tap            |
| 3 | Joystick dead zone | None; 5 % of the reach           | proposed: 5 %                |
| 4 | Joystick response  | Linear; squared for fine control | proposed: linear             |
| 5 | Gauge range        | ±30°; ±90°                       | proposed: ±30°               |
