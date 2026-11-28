---
title: "Connect Screen Design"
type: design
status: draft
version: 0.1.0
component: "connect-screen"
date: 2026-11-28
---

| Field     | Value                 |
|-----------|-----------------------|
| Title     | Connect Screen Design |
| Type      | design                |
| Status    | draft                 |
| Version   | 0.1.0                 |
| Component | connect-screen        |
| Date      | 2026-11-28            |

> The screen where the operator finds a robot, links to it and sees what the link can do. It shows the
> [link manager](link-manager.md)'s state and adds no link logic of its own. Permissions and the
> Bluetooth-on request come from the [app shell](app-shell.md), Parts D and E.

---

## Responsibilities

- Starting and stopping a scan, and listing each robot found with its name and signal strength.
- Linking to the robot the operator chooses.
- Showing each step of linking: connecting, checking the version, pairing, agreeing the MTU.
- Showing the linked robot's identity, its protocol version, the MTU and which features are usable.
- Explaining why the last link failed, in words the operator can act on.
- Showing a reconnection and letting the operator stop it.
- Ending the link when the operator asks.

---

## Component Details

### Part A — One view per link phase

The screen shows one view, chosen by the link phase:

| Phase                     | View                                                           |
|---------------------------|----------------------------------------------------------------|
| Unavailable               | The shell's notice: permission, Bluetooth off or not available |
| Idle                      | *Scan*; the last failure, if any                               |
| Scanning                  | *Stop*; the robots found so far                                |
| Connecting to negotiating | The robot's address and the present step; *Cancel*             |
| Ready                     | Link details; *Disconnect*                                     |
| Reconnecting              | The attempt number; *Stop*                                     |

A tap on a robot in the list links to it. The link manager ends the scan first. *Cancel*, *Stop* and
*Disconnect* all end the link and return to idle.

### Part B — Scan list

Each robot appears once. The list shows its name, or *Unnamed robot* when it advertises none, its
address and its signal strength as one to four bars. The strongest signal is first. The list is
cleared when a new scan starts. It keeps the robots found when the scan stops, until the next scan.

| Bars | Signal strength     |
|------|---------------------|
| 4    | −60 dBm or stronger |
| 3    | −70 dBm to −61 dBm  |
| 2    | −80 dBm to −71 dBm  |
| 1    | weaker than −80 dBm |

### Part C — Linking steps

While linking, the screen names the present step: *connecting*, *checking the version*, *pairing* or
*agreeing the MTU*. During pairing it says that the platform may ask to pair, because the platform
shows that dialog itself ([link manager](link-manager.md), Part C).

### Part D — Link details

When the link is ready, the screen shows the robot's model, manufacturer and firmware revision as the
robot publishes them, the protocol version, and the MTU. It lists each feature as usable or not. For a
feature that the MTU is too small for, it names the MTU the feature needs
([robot session](robot-session.md), Part B).

### Part E — Failures

After a failed link, idle shows why, with what the operator can do:

| Failure              | Message says                                                     |
|----------------------|------------------------------------------------------------------|
| Could not connect    | The robot did not answer; move closer and scan again             |
| Other major version  | The robot's and the app's protocol versions; which one to update |
| No version published | The robot firmware is too old for this app; update the firmware  |
| Unreadable version   | The text the robot published; update the firmware                |
| Pairing failed       | Pairing did not finish; scan and try again                       |

The message stays until the next scan or link.

---

## Interfaces

### Provided

| Interface      | Purpose                         | Contract                                                   |
|----------------|---------------------------------|------------------------------------------------------------|
| Connect screen | Scan, link, details, disconnect | One view per link phase; every action ends in a link phase |

### Required

| Interface     | Purpose                                     | Contract                                 |
|---------------|---------------------------------------------|------------------------------------------|
| Link manager  | Link state, scan results, scan, link, end   | [Link manager design](link-manager.md)   |
| Robot session | Usable features                             | [Robot session design](robot-session.md) |
| App shell     | Permission, Bluetooth-on and settings flows | [App shell design](app-shell.md)         |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Scanning : Scan
    Scanning --> Idle : Stop
    Scanning --> Linking : Robot tapped
    Linking --> Ready : MTU agreed
    Linking --> Idle : Failure, shown / Cancel
    Ready --> Reconnecting : Link lost
    Reconnecting --> Ready : Link back
    Reconnecting --> Idle : Stop / Failure, shown
    Ready --> Idle : Disconnect
```

---

## Constraints & Limitations

| Constraint    | Value / Description                                                       |
|---------------|---------------------------------------------------------------------------|
| Signal bars   | A guide only; signal strength varies with the phone and the room          |
| Identity text | Shown as the robot publishes it; an absent value shows as *not published* |
| One robot     | Linking to a second robot ends the first link                             |

---

## Decisions

| # | Decision        | Options                                      | Status                         |
|---|-----------------|----------------------------------------------|--------------------------------|
| 1 | Scan list order | Order found; strongest signal first          | proposed: strongest first      |
| 2 | Failure message | Until dismissed; until the next scan or link | proposed: until next scan/link |
| 3 | Signal display  | dBm number; one to four bars                 | proposed: bars                 |
