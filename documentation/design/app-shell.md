---
title: "App Shell Design"
type: design
status: draft
version: 0.2.0
component: "app-shell"
date: 2026-12-05
---

| Field     | Value            |
|-----------|------------------|
| Title     | App Shell Design |
| Type      | design           |
| Status    | draft            |
| Version   | 0.2.0            |
| Component | app-shell        |
| Date      | 2026-12-05       |

> The frame around the screens: it builds the parts of the app once, moves between the screens, tells
> the [robot session](robot-session.md) when the app leaves or enters the foreground, and gets the
> Bluetooth permissions. Each screen has its own design.

---

## Responsibilities

- Building the link manager and the robot session once per app process, and a state holder for each screen.
- Showing one screen at a time and moving between the four screens: connect, drive, tuning, calibration.
- Showing, on every screen, whether a robot is connected.
- Telling the robot session when the app leaves and when it enters the foreground.
- Asking for the Bluetooth permissions when the operator first scans, and explaining a refusal.
- Asking the operator to turn Bluetooth on when it is off.
- Applying one dark theme to every screen.

---

## Component Details

### Part A — Wiring

The shell builds every long-lived part once, when the app process starts, and passes each part to the
parts that need it. Nothing looks a part up by name. The link manager and the robot session live as
long as the process, so a screen rotation or a move between screens never drops the link.

Each screen gets a state holder that survives a configuration change. The state holder reads the
robot session and gives the screen one immutable state. The screen sends the operator's actions back
to the state holder. A screen holds no state of its own that matters after a rotation.

The transport under the link manager is built once, at start-up. It is the platform Bluetooth radio
with the [demo transport](demo-transport.md) beside it: a scan lists the real robots and the demo robot,
and the operator's choice selects the transport for the connection. The radio's availability applies
to both.

### Part B — Navigation

Four screens sit in one bottom bar: connect, drive, tuning, calibration. The app opens on connect.
Every screen can be opened at any time. A screen that needs a ready link shows why it cannot act and
offers to open connect; it does not hide itself. The back action from any screen other than connect
returns to connect; from connect it leaves the app.

A link indicator sits in the top bar of every screen. It shows the link phase from the session state:
not connected, connecting, ready, or reconnecting. Fault and link-loss banners are step 5.7.

### Part C — Foreground and background

The shell reports to the robot session when the whole app, not one screen, leaves or enters the
foreground. A rotation is not a move to the background. The session then applies its own rules
([robot session](robot-session.md), Part E).

### Part D — Bluetooth permissions

The shell asks for permissions at the point of use: when the operator first taps *Scan*. It does not
ask at start-up. The permissions are those the platform version needs to scan for and connect to a
nearby device without its location.

```mermaid
stateDiagram-v2
    [*] --> Unknown
    Unknown --> Granted : Already granted
    Unknown --> Asking : Operator taps Scan
    Asking --> Granted : Operator allows
    Asking --> Denied : Operator refuses
    Denied --> Asking : Operator taps Scan again
    Denied --> Blocked : Platform will not ask again
    Blocked --> Granted : Operator allows in system settings
    Granted --> [*]
```

- **Denied:** the connect screen explains that the app needs the permission to find the robot, and
  keeps *Scan* available to ask again.
- **Blocked:** the explanation offers to open the app's system settings, because the platform no
  longer shows the request.
- **Granted while away:** when the app returns to the foreground, the shell checks again, so a
  permission given in system settings takes effect without a restart.

### Part E — Bluetooth off

When Bluetooth is off, the connect screen says so and offers to turn it on through the platform's
own request. Scanning starts only after Bluetooth is on and the permissions are granted.

---

## Interfaces

### Provided

| Interface  | Purpose                         | Contract                                                            |
|------------|---------------------------------|---------------------------------------------------------------------|
| Screen set | The four screens and the bar    | One screen visible; connect first; every screen reachable at once   |
| Permission | Permission state for the screen | Unknown, granted, denied or blocked; asked only at the point of use |
| Lifecycle  | Foreground changes, to session  | One event per real change; a rotation sends nothing                 |

### Required

| Interface        | Purpose                            | Contract                                 |
|------------------|------------------------------------|------------------------------------------|
| Robot session    | State, commands, lifecycle         | [Robot session design](robot-session.md) |
| Link manager     | Scan, connect, disconnect          | [Link manager design](link-manager.md)   |
| Transport        | The Bluetooth or demo transport    | [Link manager design](link-manager.md)   |
| Platform prompts | Permission and Bluetooth-on dialog | The platform shows them; the app waits   |

---

## Block Diagram

```mermaid
graph TD
    P[App process start] --> W[Wiring]
    W --> T[Transport]
    W --> LM[Link manager]
    W --> S[Robot session]
    W --> SH[Screen state holders]
    LM --> T
    S --> LM
    SH --> S
    SH --> LM
    NAV[Navigation and top bar] --> SC[Screens]
    SC --> SH
    LC[App lifecycle] --> S
```

---

## Constraints & Limitations

| Constraint      | Value / Description                                                               |
|-----------------|-----------------------------------------------------------------------------------|
| Process death   | The link does not survive it. On return the app opens on connect                  |
| One robot       | The shell wires one session; a second robot needs a new link                      |
| Permission text | The platform's dialog cannot be changed; only the explanation before and after it |
| Older platforms | Before the nearby devices permission, a scan also needs location services on      |
| Bluetooth on    | After the operator turns Bluetooth on, the scan needs one more tap                |

---

## Decisions

| # | Decision               | Options                                      | Status                             |
|---|------------------------|----------------------------------------------|------------------------------------|
| 1 | Wiring                 | Manual construction; injection framework     | decided in the roadmap: manual     |
| 2 | Screen layout          | Bottom bar of four; one screen with sections | proposed: bottom bar of four       |
| 3 | Screens without a link | Hide them; show them with a reason           | proposed: show with a reason       |
| 4 | Permission timing      | At start-up; at the first scan               | proposed: at the first scan        |
| 5 | Theme                  | Dark only; follow the system                 | proposed: dark only, as the mockup |
