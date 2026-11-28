---
title: "Calibration Screen Design"
type: design
status: draft
version: 0.1.0
component: "calibration-screen"
date: 2026-11-28
---

| Field     | Value                     |
|-----------|---------------------------|
| Title     | Calibration Screen Design |
| Type      | design                    |
| Status    | draft                     |
| Version   | 0.1.0                     |
| Component | calibration-screen        |
| Date      | 2026-11-28                |

> The screen where the operator sets the robot's physical calibration: the sensor axis map, the
> stillness limit, the upright offset, the motor and encoder signs and the wheel geometry. It sends each
> change through the [robot session](robot-session.md), Part F, and shows the values the robot holds
> after it. The robot's rules come from its
> [calibration design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/calibration.md).

---

## Responsibilities

- Loading every calibration value when the link becomes ready.
- Showing and changing the axis map, the stillness limit, the upright offset, the signs and the geometry.
- Capturing the upright offset from the robot's present pitch.
- Showing the values the robot holds after each accepted change.
- Asking the operator to run *Calibrate* after a change that clears the gyroscope bias, and sending it.
- Disabling the changes while the robot is armed, and saying why.
- Showing why loading or a change failed, and letting the operator load again.

---

## Component Details

### Part A — Loading

When the link becomes ready and calibration is usable, the screen reads every value. Each new link
reads again. A failed read shows the reason and a *Load again* control; the screen never reads again by
itself.

### Part B — Changes

One change is sent at a time. After the robot accepts it, the session reads every value again, and the
screen shows what it read. When the robot accepts a change but that read fails, the screen says so and
offers *Load again*.

| Group          | Control                                                                  | Sent when             |
|----------------|--------------------------------------------------------------------------|-----------------------|
| Axis map       | For each body axis x, y and z: one sensor axis, +x to −z                 | *Apply* tapped        |
| Stillness      | A number in rad/s                                                        | *Apply* tapped        |
| Upright offset | The present offset in degrees; *Capture* takes the robot's present pitch | *Capture* tapped      |
| Motor signs    | Left and right: normal or inverted                                       | The switch is changed |
| Encoder signs  | Left and right: normal or inverted                                       | The switch is changed |
| Geometry       | Wheel radius and track in mm, gear ratio without unit                    | *Apply* tapped        |

The axis map's *Apply* is disabled until each sensor axis is used once. A number that is not a number
is not sent. Before *Capture*, the screen tells the operator to hold the robot upright and still.

### Part C — Recalibrate

A change to the axis map or the stillness limit clears the robot's gyroscope bias, so the robot cannot
arm until it calibrates again. After the robot accepts such a change, a banner asks the operator to run
*Calibrate*, with the control to send it. The banner stays until the robot reports *calibrating* and then
*idle* again, or until the link ends.

### Part D — Armed

While the robot reports *armed*, every change and the *Calibrate* control are disabled, and the screen
says to disarm first. The values stay visible. The robot also refuses changes while armed; a refusal
that comes anyway is shown.

### Part E — Failures

| Result                  | Screen shows                                                        |
|-------------------------|---------------------------------------------------------------------|
| Refused while armed     | The robot is armed; disarm first                                    |
| Refused while loading   | The robot is still loading its calibration; try again               |
| Invalid request         | The robot did not accept the value                                  |
| Rejected                | The value cannot be sent; nothing was sent                          |
| Accepted, read failed   | The change was made, but the values could not be read; *Load again* |
| Link error or malformed | The reason                                                          |

---

## Interfaces

### Provided

| Interface          | Purpose                            | Contract                                           |
|--------------------|------------------------------------|----------------------------------------------------|
| Calibration screen | Read, change, capture, recalibrate | One change at a time; changes disabled while armed |

### Required

| Interface     | Purpose                                       | Contract                                 |
|---------------|-----------------------------------------------|------------------------------------------|
| Robot session | Mode, usable features, calibration, calibrate | [Robot session design](robot-session.md) |
| App shell     | Screens that need a ready link                | [App shell design](app-shell.md), Part B |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Loading : Link ready, calibration usable
    Loading --> Shown : Values read
    Loading --> Failed : Read failed
    Failed --> Loading : Load again
    Shown --> Changing : Apply, Capture or a switch
    Changing --> Shown : Values read again, or refusal shown
    Changing --> Failed : Accepted, read failed
```

---

## Constraints & Limitations

| Constraint   | Value / Description                                                                 |
|--------------|-------------------------------------------------------------------------------------|
| Bias state   | The robot does not report its bias; the banner follows the changes this screen made |
| Saved values | The robot keeps changes as its own persistence decides                              |
| Units        | Radius and track are shown in mm and sent in m                                      |

---

## Decisions

| # | Decision            | Options                                         | Status                              |
|---|---------------------|-------------------------------------------------|-------------------------------------|
| 1 | When to send        | On every edit; on *Apply* for groups            | proposed: *Apply*; switches at once |
| 2 | Recalibrate prompt  | Text only; banner with a *Calibrate* control    | proposed: banner with the control   |
| 3 | Upright entry       | Capture only; capture and a typed value         | proposed: capture only              |
| 4 | Changes while armed | Block in the app; send and let the robot refuse | proposed: disable, as on tuning     |
