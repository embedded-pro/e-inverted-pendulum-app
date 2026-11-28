---
title: "Tuning Screen Design"
type: design
status: draft
version: 0.1.0
component: "tuning-screen"
date: 2026-11-28
---

| Field     | Value                |
|-----------|----------------------|
| Title     | Tuning Screen Design |
| Type      | design               |
| Status    | draft                |
| Version   | 0.1.0                |
| Component | tuning-screen        |
| Date      | 2026-11-28           |

> The screen where the operator chooses the robot's balance strategy and changes its parameters. It
> shows what the robot describes and sends changes through the [robot session](robot-session.md),
> Part F. The robot decides whether a change is allowed; the screen shows its decision.

---

## Responsibilities

- Loading the strategy list and the parameters of the active strategy when the link becomes ready.
- Showing the strategies and selecting another one.
- Showing each parameter with its name, value and range, and changing it within the range.
- Showing the value the robot holds after each change, accepted or refused.
- Disabling the controls while the robot is armed, and saying why.
- Showing why loading or a change failed, and letting the operator load again.

---

## Component Details

### Part A — Loading

When the link becomes ready and tuning is usable, the screen loads the strategy list and then the
parameters of the active strategy. While it loads, it says so. Each new link loads again, because the
robot may have reset. A failed load shows the reason and a *Load again* control; the screen never loads
again by itself.

### Part B — Strategies

The strategies show as a row of choices, with the active one marked. A tap on another strategy selects
it. When the robot accepts, the screen loads the parameters of the new strategy. When it refuses, the
screen shows the refusal and keeps the previous strategy marked.

### Part C — Parameters

Each parameter shows its name, its value and a slider over its range, with the range ends shown. The
value is shown with three significant digits. Moving the slider shows the new value at once, but the
screen writes it only when the operator lets go, so one change is one write. The reply's value then
replaces the shown value, whether the write was accepted or refused. While a write is pending, that
parameter's slider is disabled.

### Part D — Armed

While the robot reports *armed*, every strategy and parameter control is disabled, and the screen says
to disarm first. The robot also refuses changes while armed. The screen disables the controls so the
operator does not try. A change sent just before the robot armed can still be refused; the screen then
shows the refusal ([robot session](robot-session.md), Part F).

### Part E — Failures

| Result       | Screen shows                                                        |
|--------------|---------------------------------------------------------------------|
| Refused      | The robot refused the change; the value it holds                    |
| Not usable   | Tuning is not usable on this link, and why (see the connect screen) |
| Out of range | The value is outside the parameter's range; nothing was sent        |
| Link error   | The change or load failed; the reason                               |
| Malformed    | The robot's reply could not be read                                 |

---

## Interfaces

### Provided

| Interface     | Purpose                         | Contract                                                    |
|---------------|---------------------------------|-------------------------------------------------------------|
| Tuning screen | Strategies, parameters, changes | One write per slider release; controls disabled while armed |

### Required

| Interface     | Purpose                               | Contract                                 |
|---------------|---------------------------------------|------------------------------------------|
| Robot session | Mode, usable features, tuning service | [Robot session design](robot-session.md) |
| App shell     | Screens that need a ready link        | [App shell design](app-shell.md), Part B |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Loading : Link ready, tuning usable
    Loading --> Shown : Strategies and parameters loaded
    Loading --> Failed : Load failed
    Failed --> Loading : Load again
    Shown --> Selecting : Another strategy tapped
    Selecting --> Loading : Accepted
    Selecting --> Shown : Refused or failed, shown
    Shown --> Writing : Slider released
    Writing --> Shown : Reply value shown
```

---

## Constraints & Limitations

| Constraint      | Value / Description                                                             |
|-----------------|---------------------------------------------------------------------------------|
| Load time       | One request per strategy and per parameter; a large strategy loads more slowly  |
| Slider accuracy | The slider moves in steps of 1/100 of the range; finer values need a later step |
| Saved values    | The robot keeps or loses changes as its own persistence decides                 |

---

## Decisions

| # | Decision             | Options                                         | Status                              |
|---|----------------------|-------------------------------------------------|-------------------------------------|
| 1 | Changes while armed  | Block in the app; send and let the robot refuse | decided in the roadmap: disable     |
| 2 | When to write        | While dragging; on release                      | proposed: on release                |
| 3 | Value entry          | Slider only; slider and a typed number          | proposed: slider only for now       |
| 4 | Reload after failure | Automatic; on the operator's request            | proposed: on the operator's request |
