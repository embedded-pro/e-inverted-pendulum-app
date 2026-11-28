---
title: "Robot Session Design"
type: design
status: draft
version: 0.3.3
component: "robot-session"
date: 2026-11-28
---

| Field     | Value                |
|-----------|----------------------|
| Title     | Robot Session Design |
| Type      | design               |
| Status    | draft                |
| Version   | 0.3.3                |
| Component | robot-session        |
| Date      | 2026-11-28           |

> The robot as the user interface sees it: one state to show and a few commands to give. It sits on
> the [link manager](link-manager.md) and the [protocol codec](protocol-codec.md), and adds the
> meaning they leave out. It never decides whether a command is safe; the robot's safety supervisor
> does, and the session reports what it decided.

---

## Responsibilities

- Publishing one session state: link phase, robot mode, latched cause, last command and outcome,
  the latest telemetry sample, and which features are usable.
- Subscribing to mode and telemetry when the link becomes ready, and reading the mode once.
- Sending mode commands (arm, disarm, clear fault, calibrate) and reporting the robot's outcome.
- Sending motion setpoints at a fixed rate while the operator drives, ramping them to zero on release.
- Stopping motion at once when the link is lost or the app leaves the foreground.
- Ending the link when the app stays in the background for longer than a set time.
- Reading the strategy list and parameter descriptions, selecting a strategy and writing a parameter.
- Reading every calibration value, changing one value or group, and capturing the upright offset.
- Refusing a feature that the MTU or the robot's protocol version does not support.

---

## Component Details

### Part A — One state for the user interface

The user interface reads one state stream and nothing else. The state joins what the link manager
knows (phase, MTU, device identity) with what the robot reports (mode, cause, telemetry). Each field
keeps its last value until a newer one arrives. After link loss the robot fields clear, so the user
interface never shows a stale mode as current.

A malformed mode or telemetry frame is dropped and counted. It does not clear the last good value.
The count runs for the whole session, across links, so a robot that keeps sending bad frames shows.

The mode notifies only when it changes. The session therefore subscribes first and reads the mode
once after that. The read applies only if no notification arrived while it was pending, so an older
read never hides a newer mode.

### Part B — Feature availability

A feature is usable when the link is ready, the robot's protocol version has it, and the MTU fits its
largest value ([link manager](link-manager.md), Part D):

| Feature      | Needs MTU of at least |
|--------------|-----------------------|
| Mode, motion | 23                    |
| Telemetry    | 29                    |
| Calibration  | 33                    |
| Tuning       | 36                    |

The session refuses a request for an unusable feature before it reaches the link, and the state says
which features are usable, so the user interface can disable the matching controls. A feature whose
subscription fails is removed from the usable set for the rest of the link.

### Part C — Mode commands

A mode command is an acknowledged write of one command byte. One command is in flight at a time. The
robot records the command at once but updates its readable mode value only on its next tick, so after
the acknowledgement the session waits 50 ms and reads the mode value. When its last command is the one
just sent, its outcome is the result: accepted or refused. Otherwise the session reads again, every
50 ms, at most four times, and then reports unknown. It never writes the command again. The shown mode
comes from the mode notification, not from this read. The session never retries a refused command; the
operator decides. The robot's supervisor decides whether a command is allowed in the current mode.

### Part D — Driving

The operator drives with two setpoints: forward velocity and yaw rate. While the operator drives, the
session sends the latest setpoints every 50 ms (20 Hz). This keeps ten writes inside the robot's
500 ms command timeout, so one lost write never lets the robot start to slow down.

When the operator lets go, the session ramps both setpoints to zero at the robot's own decay rate,
0.5 m/s² and 1.6 rad/s², still at 20 Hz, and then sends nothing. An instant zero would demand a violent
pitch correction. For the same reason, the robot decays its setpoints this way after its command
timeout. From full speed the ramp takes 2 s. A new touch during the ramp starts driving again from the
new setpoints at once. A setpoint outside the robot's range is refused by the codec and not sent.

Driving stops at once, with no stop setpoint, when:

- the link leaves *ready*, or its notifications end: the robot zeroes its own setpoints on link loss;
- the app leaves the foreground: the robot's command timeout then decays the setpoints to zero,
  as gently as the ramp.

Driving does not start again by itself. The operator must let go and touch the controls again.

### Part E — Background

When the app leaves the foreground, the session stops driving at once. If the app has not returned
after 60 s, the session ends the link. The robot keeps balancing in place. Returning within 60 s
keeps the link, but driving still needs a new touch.

### Part F — Tuning and calibration

Tuning and calibration go through one request queue each ([link manager](link-manager.md), Part G).
The session builds each request with the codec, sends it, and decodes the reply.

- **Strategy list:** describe each strategy index from 0 until the robot reports the count.
- **Parameters:** describe each parameter index of the active strategy the same way.
- **Write:** check the value against the parameter's range before sending. The reply carries the value
  the robot now holds, which replaces the shown value whether the write was accepted or refused.
- **Calibration:** read all values; after each accepted change, read all values again. No other request
  goes between a change and its read. When that read fails, the result still says the change was accepted.

A list stops at the first request that is not accepted, and reports that result. A malformed reply,
a timeout or a link error ends the request with that error. Nothing is retried.

The robot refuses tuning and calibration changes while armed. The session reports that refusal; it
does not block the request itself, because the robot's mode may have changed since the last report.

---

## Interfaces

### Provided

| Interface     | Purpose                                              | Contract                                                                  |
|---------------|------------------------------------------------------|---------------------------------------------------------------------------|
| Session state | Everything the user interface shows                  | A stream that always holds a value; robot fields clear on link loss       |
| Mode command  | Arm, disarm, clear fault, calibrate                  | Result: accepted, refused, unknown or a link error; never retried         |
| Drive         | Operator setpoints, and release                      | 20 Hz while driving; ramp to zero on release; stops on loss or background |
| Lifecycle     | App entered or left the foreground                   | Background: stop driving now; end the link after 60 s                     |
| Tuning        | Strategies, parameters, select, write                | Refused before sending when unusable or out of range                      |
| Calibration   | Read all, change one value or group, capture upright | Refused before sending when unusable                                      |

### Required

| Interface      | Purpose                                         | Contract                                       |
|----------------|-------------------------------------------------|------------------------------------------------|
| Link manager   | Link state, data path, motion queue, disconnect | [Link manager design](link-manager.md)         |
| Request queues | One for tuning, one for calibration             | [Link manager design](link-manager.md), Part G |
| Protocol codec | Encode requests, decode values                  | [Protocol codec design](protocol-codec.md)     |
| Timebase       | Drive rate and background delay                 | Monotonic; replaceable in tests                |

Boundaries:

- The robot's supervisor decides what a mode allows. The session reports the decision.
- The user interface owns gestures, such as hold-to-arm, and the operator's setpoints.

---

## Data Model

| Entity        | Field                 | Type / Unit                       | Notes                              |
|---------------|-----------------------|-----------------------------------|------------------------------------|
| Session state | link                  | link phase                        | From the link manager              |
| Session state | mode, cause           | codes, or unknown                 | Cleared on link loss               |
| Session state | last command, outcome | codes, or unknown                 | Cleared on link loss               |
| Session state | telemetry             | latest sample                     | Cleared on link loss               |
| Session state | usable features       | set of features                   | From link phase, MTU and version   |
| Session state | dropped frames        | count                             | Malformed mode or telemetry frames |
| Drive input   | velocity, yaw rate    | m/s, rad/s                        | Within the robot's range           |
| Mode result   | outcome               | accepted, refused, unknown, error |                                    |

---

## State Machine

Driving:

```mermaid
stateDiagram-v2
    [*] --> Stopped
    Stopped --> Driving : Operator touches, link ready, foreground
    Driving --> Driving : Every 50 ms, send latest setpoints
    Driving --> Ramping : Operator lets go
    Ramping --> Ramping : Every 50 ms, step towards zero
    Ramping --> Stopped : Setpoints at zero, send nothing
    Ramping --> Driving : Operator touches again
    Ramping --> Stopped : Link not ready or app to background
    Driving --> Stopped : Link not ready, send nothing
    Driving --> Stopped : App to background, send nothing
```

Background:

```mermaid
stateDiagram-v2
    [*] --> Foreground
    Foreground --> Background : App leaves the foreground, stop driving
    Background --> Foreground : App returns within 60 s
    Background --> Ended : 60 s elapsed, end the link
    Ended --> Foreground : App returns
```

---

## Sequence Diagrams

Arm, drive, release.

```mermaid
sequenceDiagram
    participant UI as User interface
    participant S as Robot session
    participant L as Link manager
    participant R as Robot

    UI->>S: Arm
    S->>L: Write mode command (acknowledged)
    S->>L: Read mode
    L-->>S: Mode ARMED, last command arm, accepted
    S-->>UI: Accepted
    UI->>S: Drive (0.3 m/s, 0 rad/s)
    loop Every 50 ms
        S->>L: Motion setpoints
        L->>R: Write without response
    end
    UI->>S: Release
    loop Every 50 ms until zero
        S->>L: Setpoints stepped towards zero
    end
```

---

## Block Diagram

```mermaid
graph LR
    UI[User interface] --> S[Robot session]
    S --> LM[Link manager]
    S --> TQ[Tuning queue]
    S --> CQ[Calibration queue]
    S --> C[Protocol codec]
    S --> TB[Timebase]
    TQ --> LM
    CQ --> LM
```

---

## Constraints & Limitations

| Constraint         | Value / Description                                                                                                                                                                |
|--------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Drive rate         | 20 Hz; ten writes inside the robot's 500 ms command timeout                                                                                                                        |
| Release            | Ramp at 0.5 m/s² and 1.6 rad/s², then silence                                                                                                                                      |
| Background delay   | 60 s before the link ends                                                                                                                                                          |
| Mode outcome       | Read 50 ms after the write, up to four reads. The same command with the same outcome twice in a row cannot be told from the earlier one: the mode value carries no sequence number |
| Tuning description | One request per strategy and per parameter; a large strategy takes longer                                                                                                          |

---

## Decisions

| # | Decision                           | Options                                                     | Status                                   |
|---|------------------------------------|-------------------------------------------------------------|------------------------------------------|
| 1 | Drive rate                         | 10 Hz; 20 Hz                                                | decided in the roadmap: 20 Hz            |
| 2 | Mode outcome                       | Read after write; wait for the mode notification            | proposed: read after write               |
| 3 | Stop setpoint on background        | Send one stop; send nothing and rely on the robot's timeout | proposed: send nothing                   |
| 4 | Restart driving after interruption | Resume while touched; require a new touch                   | proposed: require a new touch            |
| 5 | Tuning changes while armed         | Block in the app; send and report the robot's refusal       | proposed: send and report                |
| 6 | Background delay                   | 60 s; other                                                 | decided in the link manager design: 60 s |
| 7 | Release                            | One stop setpoint; ramp at the robot's decay rate           | proposed: ramp (changes roadmap 4.4)     |
