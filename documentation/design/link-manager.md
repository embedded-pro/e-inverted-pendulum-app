---
title: "Link Manager Design"
type: design
status: draft
version: 0.5.0
component: "link-manager"
date: 2026-12-06
---

| Field     | Value               |
|-----------|---------------------|
| Title     | Link Manager Design |
| Type      | design              |
| Status    | draft               |
| Version   | 0.5.0               |
| Component | link-manager        |
| Date      | 2026-12-06          |

> Owns the radio link to one robot: finding it, connecting, checking it, pairing, and keeping the link
> up. It moves bytes and reports state. It never decides what the bytes mean; the
> [protocol codec](protocol-codec.md) does. The robot's side of the link:
> [BLE Service Design](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/design/ble-service.md).

---

## Responsibilities

- Reporting whether the link can work at all: radio present, radio on, permissions granted.
- Scanning for robots that advertise the robot control service, and listing each with its name,
  address and signal strength.
- Connecting to the one robot the operator chooses.
- Reading the robot's Device Information and running the version check before pairing.
- Pairing, and pairing again when the robot has forgotten an earlier bond.
- Negotiating the attribute MTU and reporting the agreed value.
- Subscribing to the robot's notifications and passing each value on unchanged.
- Writing values to the robot, with the motion characteristic on a latest-value-wins path.
- Detecting link loss and reconnecting to the same robot until the operator stops it.
- Publishing the link state as a stream that always holds the current state.

---

## Component Details

### Part A — One robot, one link

The robot accepts one client. The link manager therefore holds at most one robot. Choosing another
robot ends the current link first. The old link is fully closed before the new one starts.
The chosen robot is remembered by its address, which the robot derives from its factory identity
and keeps across resets.

All link work runs in one confined context, so two operations never change the state at once.

### Part B — Check before pairing

The order after the connection is fixed: read the Device Information service, check the version,
then pair. Reading the Device Information service needs no encryption. An incompatible robot is
therefore refused before the platform shows its pairing dialog. The link ends, the state shows the
reason, and the link manager does not reconnect.

### Part C — Pairing and stale bonds

Pairing is Just Works with encryption. After the version check the link manager starts encryption
itself: it pairs when the platform holds no bond for this robot, and encrypts with the bond otherwise.
It does not wait for a write to start it, because the robot demands encryption only on commanding
writes.

The robot keeps bonds in volatile memory, so after a robot reset the platform can hold a bond the
robot no longer has. Encryption with that bond then fails. On that failure the link manager removes
the platform's bond for this robot and pairs once more. A second failure ends the link with the
reason *pairing failed*. It never loops.

### Part D — MTU

After pairing, the link manager requests the largest MTU the platform allows and reports the agreed
value. The robot sends a value only when it fits; the minimum MTU for each feature follows from the
firmware's value sizes plus the 3-byte attribute header:

| Feature              | Largest value | Minimum MTU |
|----------------------|---------------|-------------|
| Mode                 | 4 bytes       | 23          |
| Telemetry            | 26 bytes      | 29          |
| Calibration read-all | 30 bytes      | 33          |
| Tuning descriptions  | 33 bytes      | 36          |

Below 36 the link is still *ready*. The state carries the MTU, and the layers above switch off the
features that do not fit. The link manager does not refuse a small MTU.

### Part E — Writes and notifications

Every notification is passed on with its characteristic and bytes, in arrival order. The link manager
does not decode, merge or drop notifications.

Writes on the motion characteristic are *write without response*. At most one is waiting at a time.
A newer motion value replaces a waiting older one, so a slow link never builds a queue of stale
setpoints. Every other write waits for the robot's acknowledgement and reports success or failure.
A motion value sent before *ready*, or still waiting when the link is lost, is dropped. It is never
sent on the next link, because the operator's input has moved on.

### Part F — Link loss and reconnection

A link that drops after *ready* is not an error the operator caused, so the link manager reconnects
to the same robot. It waits 1 s, then 2 s, 4 s and 8 s, then every 10 s. It stops when the operator
disconnects or chooses another robot. Each reconnection runs the whole sequence again: version
check, pairing, MTU.

A link that fails before *ready* is not retried. The state shows the reason, and the operator decides.

### Part G — Request and response

Tuning and calibration are request and response on one characteristic. The robot ignores a request
that arrives while it still sends the previous reply. A request queue above the link manager therefore
keeps one request in flight: the next one waits for the reply or the timeout.

A reply counts only when it repeats the first two bytes of the request, the operation and the index or
side. A late reply to an earlier request is ignored. A request without a matching reply after 2 s ends
with a timeout and is not retried; the operator decides. A caller that gives up still holds the queue
until its reply or timeout, so the next request never reaches the robot while it sends a reply.

The first request enables notifications before it writes, so the reply cannot be missed. Notifications
then stay on until the link ends, and the next request enables them again. A reply left over from an
earlier request is dropped before each write.

---

## Interfaces

### Provided

| Interface     | Purpose                                      | Contract                                                                   |
|---------------|----------------------------------------------|----------------------------------------------------------------------------|
| Link state    | Current state, robot, MTU and failure reason | A stream that always holds a value; every change is published              |
| Scan results  | Robots found while scanning                  | Each robot once, updated when its signal strength changes; cleared on scan |
| Connect       | Start the sequence to one robot              | Ends any current link first                                                |
| Disconnect    | End the link and stop reconnecting           | Always succeeds; ends in *idle*                                            |
| Notifications | Values notified by the robot                 | Characteristic and bytes, in arrival order, only while *ready*             |
| Write         | Value to a characteristic                    | Motion: latest value wins. Others: acknowledged, with success or failure   |
| Read          | Current value of a characteristic            | Only while *ready*                                                         |

### Required

| Interface      | Purpose                                                 | Contract                                                                 |
|----------------|---------------------------------------------------------|--------------------------------------------------------------------------|
| Platform radio | Scan, connect, discover, read, write, notify, bond, MTU | Asynchronous; reports link loss, MTU and errors; one operation at a time |
| Version check  | Compatibility from the Device Information values        | [Protocol codec](protocol-codec.md), Part E                              |
| Timebase       | Timeouts and reconnection delays                        | Monotonic; replaceable in tests                                          |

Boundaries:

- The robot session decides what each value means and what to do on link loss. The link manager
  only reports the loss.
- The request queue for tuning and calibration sits above the link manager.
- The user interface asks for permissions. The link manager reports that they are missing.

---

## Data Model

| Entity     | Field           | Type / Unit                                               | Notes                                                   |
|------------|-----------------|-----------------------------------------------------------|---------------------------------------------------------|
| Robot      | address         | text                                                      | Stable across robot resets                              |
| Robot      | name            | text                                                      | In scan results only; may be absent                     |
| Robot      | signal strength | dBm                                                       | In scan results only                                    |
| Link state | phase           | one of the states below                                   |                                                         |
| Link state | address         | text                                                      | Absent in *idle* and *scanning*                         |
| Link state | MTU             | bytes                                                     | Present from *ready*                                    |
| Link state | device identity | firmware, manufacturer, model                             | Present from *pairing*; kept in an incompatible failure |
| Link state | failure         | unavailable, incompatible, connect failed, pairing failed | Present after a failure                                 |

---

## State Machine

```mermaid
stateDiagram-v2
    [*] --> Unavailable
    Unavailable --> Idle : Radio on and permissions granted
    Idle --> Scanning : Scan
    Scanning --> Idle : Stop
    Scanning --> Connecting : Robot chosen
    Idle --> Connecting : Robot chosen
    Connecting --> Checking : Connected
    Connecting --> Idle : Timeout or error
    Checking --> Pairing : Compatible
    Checking --> Idle : Incompatible
    Pairing --> Negotiating : Encrypted
    Pairing --> Pairing : Stale bond, removed once
    Pairing --> Idle : Pairing failed
    Negotiating --> Ready : MTU agreed
    Ready --> Reconnecting : Link lost
    Reconnecting --> Connecting : Delay elapsed
    Reconnecting --> Idle : Disconnect
    Ready --> Idle : Disconnect
    Idle --> Unavailable : Radio off or permission revoked
```

---

## Sequence Diagrams

Connect to a robot that was reset since the last bond.

```mermaid
sequenceDiagram
    participant Op as Operator
    participant LM as Link manager
    participant P as Platform radio
    participant R as Robot

    Op->>LM: Connect to robot
    LM->>P: Connect
    P->>R: Connect
    LM->>P: Read Device Information
    P-->>LM: Software revision 1.0
    LM->>LM: Version check: compatible
    LM->>P: Encrypt with existing bond
    P-->>LM: Encryption failed
    LM->>P: Remove bond, pair
    P->>R: Pair (Just Works)
    P-->>LM: Encrypted
    LM->>P: Request MTU
    P-->>LM: MTU 247
    LM->>P: Enable notifications
    LM-->>Op: Ready, MTU 247
```

---

## Block Diagram

```mermaid
graph LR
    UI[User interface] --> SES[Robot session]
    SES --> LM[Link manager]
    LM --> VC[Version check]
    LM --> P[Platform radio]
    LM --> TB[Timebase]
    P --> R[Robot]
```

---

## Constraints & Limitations

| Constraint          | Value / Description                                                                                                   |
|---------------------|-----------------------------------------------------------------------------------------------------------------------|
| One robot           | One link at a time, as the robot allows                                                                               |
| Connect timeout     | 10 s from connect to *checking*                                                                                       |
| Pairing timeout     | 30 s, so the operator can answer the platform's dialog                                                                |
| Reconnection delays | 1, 2, 4, 8 s, then every 10 s, until the operator stops                                                               |
| Request reply       | 2 s timeout; one request in flight; no retry. A late reply with the same operation and index matches the next request |
| Pairing retries     | One retry after removing a stale bond                                                                                 |
| Motion writes       | At most one waiting; newer replaces older                                                                             |
| Version check       | Needs the firmware change [e-inverted-pendulum#104](https://github.com/embedded-pro/e-inverted-pendulum/issues/104)   |
| Background          | The platform can stop scanning and limit links in the background; see Decision 3                                      |

---

## Decisions

| # | Decision                      | Options                                                    | Status                                     |
|---|-------------------------------|------------------------------------------------------------|--------------------------------------------|
| 1 | Reconnection after link loss  | Automatic with capped delay; ask the operator              | proposed: automatic, capped at 10 s        |
| 2 | MTU below the largest feature | Refuse the link; ready, with features switched off         | proposed: ready, features switched off     |
| 3 | App in the background         | Keep the link; end the link after a delay; end it at once  | proposed: keep for 60 s, then end the link |
| 4 | Stale bond                    | Remove and pair once; ask the operator to forget the robot | proposed: remove and pair once             |
