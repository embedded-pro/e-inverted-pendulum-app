---
title: "On-Robot Test Plan"
type: test-plan
status: draft
version: 0.1.2
date: 2026-12-05
---

| Field   | Value              |
|---------|--------------------|
| Title   | On-Robot Test Plan |
| Type    | test-plan          |
| Status  | draft              |
| Version | 0.1.2              |
| Date    | 2026-12-05         |

> The checks that the app must pass on a real robot before the first release ([roadmap](../roadmap.md),
> step 6.2). The host tests cover the logic with the fake and demo transports, and what each screen
> shows for a given state. This plan covers what only a phone and a robot can show: the platform's
> Bluetooth, permissions and dialogs, the robot's real answers, and what the operator sees and feels.

---

## Scope

- Every screen: connect, drive, tuning, calibration, and the fault and link-loss banners.
- The demo robot, because store review uses it.
- The corner cases in the [roadmap](../roadmap.md).

Out of scope: the robot's own control quality. The firmware's test plan covers it.

---

## Set-up

| Item      | Needed                                                                                                                                                                          |
|-----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Robot     | Firmware that publishes the protocol version (e-inverted-pendulum#104)                                                                                                          |
| Phones    | One on Android 12 or later; one on Android 8 to 11                                                                                                                              |
| App build | The release build, signed, from the release workflow                                                                                                                            |
| Bench     | Firmware flashing and phone install: [bench set-up](https://github.com/embedded-pro/e-inverted-pendulum/blob/main/documentation/verification_and_validation/app-bench-setup.md) |
| Transport | The Bluetooth transport (roadmap step 3.4); the demo for D-checks                                                                                                               |
| Space     | A flat floor of at least 3 m × 3 m; a person who can catch the robot                                                                                                            |
| Record    | For each check: pass or fail, phone, firmware version, a note for each fail                                                                                                     |

Run each check on both phones unless the check names one. A check passes only when every expected
result is seen.

---

## Checks

### Connect

| ID  | Steps                                                      | Expected result                                                                |
|-----|------------------------------------------------------------|--------------------------------------------------------------------------------|
| C1  | Fresh install. Open the app. Tap *Scan*.                   | The platform asks for the nearby devices permission (location on Android 8–11) |
| C2  | Refuse the permission once.                                | The screen explains why the app needs it; *Scan* asks again                    |
| C3  | Refuse it until the platform stops asking.                 | The screen offers *Open settings*; allowing it there works on return           |
| C4  | Turn Bluetooth off. Tap *Scan*.                            | The platform asks to turn Bluetooth on                                         |
| C5  | Android 8–11 only: turn location services off. Tap *Scan*. | The scan finds nothing; note the result (known limit)                          |
| C6  | Scan with the robot on.                                    | The robot shows with its name and signal bars; the strongest robot is first    |
| C7  | Tap the robot. Allow pairing when the platform asks.       | The steps show in order; the link becomes ready; the details show the robot    |
| C8  | Check the details.                                         | Firmware, protocol and MTU match the robot; every feature shows usable         |
| C9  | Tap *Disconnect*.                                          | The screen returns to idle; the robot keeps balancing or stays idle            |
| C10 | Reset the robot. Link again.                               | The app removes the stale bond and pairs again without a manual unpair         |
| C11 | Flash firmware with another major protocol version. Link.  | The link ends before pairing; the message names both versions and the update   |

### Drive

| ID  | Steps                                                                  | Expected result                                                           |
|-----|------------------------------------------------------------------------|---------------------------------------------------------------------------|
| D1  | With the robot idle and upright, hold *Hold to arm* for less than 1 s. | Nothing is sent; the robot stays idle                                     |
| D2  | Hold it for 1 s.                                                       | The ring fills; the robot arms; the screen shows *armed* and the outcome  |
| D3  | Push the stick up, then let go.                                        | The robot drives forward, then slows to a stop smoothly, with no jerk     |
| D4  | Push the stick left.                                                   | The robot turns left, seen from above (checks the yaw sign)               |
| D5  | Push the stick to each edge.                                           | Speed reaches about 1 m/s forward and back; turn rate about 1.6 rad/s     |
| D6  | Rest a thumb at the centre.                                            | The robot does not creep                                                  |
| D7  | While driving, compare the gauge with the robot's lean.                | The gauge leans the same way; the numbers and bars change with the motion |
| D8  | Tap *Disarm*.                                                          | The robot disarms at once                                                 |
| D9  | Arm, drive, then press the phone's home button.                        | Driving stops at once; the robot slows to a stop by itself                |
| D10 | Return to the app within 60 s.                                         | The link is still ready; the stick needs a new touch to drive             |
| D11 | Leave the app in the background for more than 60 s.                    | The link ends; the robot keeps balancing in place                         |
| D12 | Turn the phone while driving.                                          | Nothing stops or resends; driving continues after a new touch             |

### Tuning and calibration

| ID | Steps                                            | Expected result                                                         |
|----|--------------------------------------------------|-------------------------------------------------------------------------|
| T1 | Open tuning.                                     | The strategies and parameters load and match the firmware console       |
| T2 | Move a slider and let go.                        | One write goes out; the value shown is the one the console then reports |
| T3 | Select the other strategy.                       | Its parameters load                                                     |
| T4 | Arm the robot. Open tuning.                      | Every control is disabled with "disarm first"                           |
| K1 | Open calibration.                                | Every value matches the firmware console                                |
| K2 | Change a motor sign.                             | The console shows the change; the screen shows the value read back      |
| K3 | Change the stillness limit.                      | The *Calibrate* banner shows; arming is refused until *Calibrate* runs  |
| K4 | Tap *Calibrate* in the banner.                   | The robot calibrates; the banner goes when the robot is idle again      |
| K5 | Hold the robot upright and still. Tap *Capture*. | The upright offset changes to the robot's present pitch                 |
| K6 | Arm the robot. Open calibration.                 | Every change and *Calibrate* are disabled with "disarm first"           |

### Faults and link loss

| ID | Steps                                            | Expected result                                                                  |
|----|--------------------------------------------------|----------------------------------------------------------------------------------|
| F1 | Arm the robot, then tip it over by hand.         | The fault banner says the robot fell, on every screen                            |
| F2 | Set the robot upright. Tap *Clear fault*.        | The robot goes to idle; the banner goes; the robot does not arm by itself        |
| F3 | While driving, walk out of range with the phone. | Driving stops; the link-loss banner shows the attempt; the robot keeps balancing |
| F4 | Walk back into range.                            | The link becomes ready again; the screens load again; driving needs a new touch  |
| F5 | During a reconnection, tap *Stop* in the banner. | The reconnection ends; the banner goes                                           |

### Demo robot

| ID | Steps                                                                    | Expected result                                                        |
|----|--------------------------------------------------------------------------|------------------------------------------------------------------------|
| M1 | With no robot near, scan, link to *Pendulum demo*, and use every screen. | Every screen works; nothing crashes                                    |
| M2 | Arm the demo and hold full speed for 5 s.                                | The fault banner says the robot fell; *Clear fault* returns it to idle |

---

## Corner cases

| Roadmap case                          | Checks                                                   |
|---------------------------------------|----------------------------------------------------------|
| Background while driving              | D9, D10, D11                                             |
| Link drops while the joystick is held | F3, F4                                                   |
| Stale bond after a robot reset        | C10                                                      |
| MTU stays at 23 bytes                 | C8 on a phone that agrees only 23 bytes, if one is found |
| Tuning reply never arrives            | Covered by host tests; note any timeout seen in T1–T3    |

---

## Exit criteria

- Every check passes on both phones, or has an issue with a fix merged and the check passes again.
- C5 and the MTU case are recorded, pass or not; they are known limits.
- The results are attached to the release pull request.
