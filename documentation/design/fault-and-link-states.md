---
title: "Fault and Link States Design"
type: design
status: draft
version: 0.2.0
component: "fault-and-link-states"
date: 2026-12-06
---

| Field     | Value                        |
|-----------|------------------------------|
| Title     | Fault and Link States Design |
| Type      | design                       |
| Status    | draft                        |
| Version   | 0.2.0                        |
| Component | fault-and-link-states        |
| Date      | 2026-12-06                   |

> Two banners that every screen shows: one for a latched robot fault and one for a lost link. They
> read the [robot session](robot-session.md) state and sit below the top bar of the
> [app shell](app-shell.md). The robot's fault rules come from its
> [safety supervisor design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/safety-supervisor.md).

---

## Responsibilities

- Showing, on every screen, that the robot is in fault, and why.
- Sending *Clear fault* when the operator asks, and showing the robot's answer.
- Showing, on every screen, that the link was lost and that the app reconnects.
- Letting the operator stop the reconnection.
- Saying what the robot does while the link is lost, from its last reported mode.

---

## Component Details

### Part A — Fault banner

While the robot reports *fault*, a banner names the latched cause:

| Cause              | Banner says                                      |
|--------------------|--------------------------------------------------|
| Fall               | The robot fell                                   |
| Driver fault       | A motor driver reported a fault                  |
| Estimate invalid   | The pitch estimate became invalid                |
| Loop stalled       | The control loop stalled                         |
| Self-test failed   | The self-test failed at start-up                 |
| Calibration failed | Calibration failed, or the robot moved during it |
| Unknown code       | An unknown cause, with its code                  |

The robot holds the fault until the operator clears it, so that a robot set upright again does not
move by itself. The banner has a *Clear fault* control. It sends the command once and shows the
outcome. The robot refuses it in any mode other than *fault*. After a clear, the robot is idle and must
be armed again. The banner goes when the robot no longer reports *fault*.

### Part B — Link-loss banner

While the link is *reconnecting*, a banner says that the link was lost and gives the attempt number.
The robot keeps its mode on link loss. The banner states this from the last mode the robot reported:

| Last mode     | Banner adds                        |
|---------------|------------------------------------|
| Armed         | The robot keeps balancing in place |
| Any other     | The robot stays in its mode        |

The banner has a *Stop* control, which ends the reconnection.
When the link becomes ready again, the banner goes and the screens load again as their own designs say.

When a link that was ready ends in a failure, for example a reconnection that the version check
refused, the banner says so and offers to open the connect screen. It stays until the next scan or
link. A link the operator starts is a new link: its failure shows on the connect screen, not here.

### Part C — Where the banners show

Both banners show below the top bar of every screen, the fault banner first. The connect screen shows
the link-loss banner too, so that the operator sees the same words everywhere. The drive screen's
joystick already returns to the centre on link loss ([drive screen](drive-screen.md), Part B).

---

## Interfaces

### Provided

| Interface        | Purpose                         | Contract                                                 |
|------------------|---------------------------------|----------------------------------------------------------|
| Fault banner     | Latched cause and *Clear fault* | Shown while the robot reports fault; one command per tap |
| Link-loss banner | Lost link and reconnection      | Shown while reconnecting, or after a ready link failed   |

### Required

| Interface     | Purpose                       | Contract                                 |
|---------------|-------------------------------|------------------------------------------|
| Robot session | Mode and cause, mode commands | [Robot session design](robot-session.md) |
| Link manager  | Link state, disconnect        | [Link manager design](link-manager.md)   |
| App shell     | Top bar and screen frame      | [App shell design](app-shell.md)         |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Clear
    Clear --> Fault : Robot reports fault
    Fault --> Clearing : Clear fault tapped
    Clearing --> Clear : Accepted, robot idle
    Clearing --> Fault : Refused or failed, shown
    Clear --> LinkLost : Link reconnecting
    LinkLost --> Clear : Link ready again
    LinkLost --> Ended : Stop, or reconnection failed
    Ended --> Clear : Next scan or link
```

---

## Constraints & Limitations

| Constraint | Value / Description                                                          |
|------------|------------------------------------------------------------------------------|
| Safety     | The app is not a safety function; the robot's supervisor decides every fault |
| Cause age  | A cause latched before the link shows as soon as the link is ready           |
| One cause  | The robot reports one latched cause; earlier causes are not shown            |

---

## Decisions

| # | Decision            | Options                         | Status                               |
|---|---------------------|---------------------------------|--------------------------------------|
| 1 | Where banners show  | Drive screen only; every screen | decided in the roadmap: every screen |
| 2 | Clear fault gesture | One tap; hold                   | proposed: one tap                    |
| 3 | Stop reconnecting   | Only on connect; in the banner  | proposed: in the banner              |
