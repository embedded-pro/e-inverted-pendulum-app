# Changelog

## [1.1.0](https://github.com/embedded-pro/e-inverted-pendulum-app/compare/v1.0.0...v1.1.0) (2026-12-06)


### Features

* Connect to the robot over Bluetooth with a Kable transport ([fc52766](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/fc52766b9e6fa2a50807b2e6f89706551c1879f0))
* Connect to the robot over Bluetooth with a Kable transport ([45acd87](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/45acd87e3d428b83d9f6bec64dea7ba6013c59a3))


### Bug Fixes

* Keep request notifications on per link; reconnect banner follows the mode ([075ef5c](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/075ef5c5ab43b2561c48c1561c5c609d3b4ad9aa))
* Release a cancelled connect and harden the Android transport ([7efd740](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/7efd740d78fe002264b7e2031b318bc7f0018a6f))

## 1.0.0 (2026-11-30)


### Features

* Add app shell with navigation, link indicator and permission flow ([f0d7674](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/f0d7674b897b2584005003d4317cde2a0f5b6763))
* Add calibration request encoders and reply decoder ([d00cea5](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/d00cea5d8aaa70923bbe923c347e237d8a17f8cf))
* Add calibration service ([7cf9a6f](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/7cf9a6f0c09e8fa2535f9968411d87586b39bbcc))
* Add demo transport and use it in the app ([28b7523](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/28b7523589ff1dc9df24c09f23d26409fee8fc65))
* Add float32 byte cursor and motion command encoder ([41b3790](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/41b3790c12baf33b50bb912cd8566424ef65a098))
* Add link manager data path ([a19728b](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/a19728bcc35272e47a0c77e4cfd9b4e9b1c1bd26))
* Add link manager state machine ([c6c7216](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/c6c72161124626d265f11852e2e2bf8156ea18e6))
* Add mode command encoder and mode state decoder ([8f4c5ad](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/8f4c5adffa106bef6ec55e38de728b15cbcc3e40))
* Add mode commands with the robot's outcome ([a75b589](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/a75b589a425688e1c5d507a64746525498f23033))
* Add motion sender with release ramp and background rule ([69771e4](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/69771e4ebc8c97ba3c556b6819ddd39ae5ae8023))
* Add platform transport interface and fake transport ([702413c](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/702413cba9518650037c6f062cc75469f071599e))
* Add protocol version check from the Device Information service ([9e283f0](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/9e283f00c815b66126cda72283a06e3892cd69e6))
* Add request queue for tuning and calibration ([cb0c828](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/cb0c828d0f02af5b50a04385e6178b0284ef9964))
* Add robot session state ([ee454f1](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/ee454f1bd4cf9ac9d06c8ee7fbb4e1bc54fe78ba))
* Add telemetry sample decoder ([de3d99d](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/de3d99d1a0f59b1b42f3cabf9cd3396da19cd1f7))
* Add tuning request encoders and reply decoder ([31c4f45](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/31c4f45355aa452232dea47de959556e023df82f))
* Add tuning service ([5f172bb](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/5f172bb2f30c35f856753ee33cf9b254101623b6))
* App shell with navigation, link indicator and permission flow ([3961d64](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/3961d64620c01df9838424acd45b5d05437d9ebf))
* Calibration request encoders and reply decoder ([1a3f514](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/1a3f5140882997f2b9855fd276b31f6518660cb7))
* Calibration screen ([605d44e](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/605d44e67e95f91d17475a9b8e4869ee9654444d))
* Calibration screen with axis map, stillness, upright, signs, geometry and recalibrate banner ([bd0daae](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/bd0daae46801d1fcaa0e22f82e0a9f67504e76d0))
* Calibration service ([70a3996](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/70a3996342181969f6901d604e1f19cb7b2c722b))
* Connect screen ([29294b6](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/29294b68bbc9665e422b36b3acb14380253ada69))
* Connect screen with scan list, linking steps, link details and failures ([a58e581](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/a58e58176a1521808d86a9904145487ba838c1f2))
* Demo transport ([aadef51](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/aadef510d2d39d19b46e3cde9936bae7b3164ea1))
* Drive screen ([1fe105e](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/1fe105ec7f67e81478f243665d8459848b2db164))
* Drive screen with hold-to-arm, joystick, pitch gauge and effort bars ([da14479](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/da144793d3bc9b40ede0f7ce134c108dda60518c))
* Fault and link-loss banners ([ebf8e62](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/ebf8e62f9fe7e688c8c4c62d039bf42c3b640a76))
* Fault and link-loss banners on every screen ([c051b6d](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/c051b6d581974519cb086d84771f41551e6ac30a))
* Float32 byte cursor and motion command encoder ([7d759dd](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/7d759dd719b5c0bc477dba269717d28206cde2f1))
* Link manager data path ([91cd3bf](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/91cd3bfbbdeb6a919e2aa94b74a350f02f577e5e))
* Link manager state machine ([5a86e23](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/5a86e2325c2104409661516b09b997fa4c38b226))
* Mode command encoder and mode state decoder ([79db988](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/79db98876f282cb38b96308a4a2fa2aa6d3c2e65))
* Mode commands with the robot's outcome ([fd09be7](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/fd09be7426ca412f248f9c33a6afb0f907f4a3a2))
* Motion sender with release ramp and background rule ([e98d86d](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/e98d86d4c4cc3535493c7ca489fc9d389f2ef444))
* Platform transport interface and fake transport ([f730110](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/f73011041c15c14ad85470729a7329d65866ef94))
* Protocol version check from the Device Information service ([452b9ce](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/452b9ce23b6a4a63e12f23cf6b272cfceac9aef3))
* Request queue for tuning and calibration ([0cb2e83](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/0cb2e8303aafe6e22b2d147f20894de031160c33))
* Robot session state ([87c18b7](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/87c18b7eed7e2a65113fff5c8d6c0a99729a7862))
* Telemetry sample decoder ([759e7fe](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/759e7feed0006d3de074196ed10d971ff3a56c3c))
* Tuning request encoders and reply decoder ([e61f136](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/e61f1362c2d002700df83d30241412a25f1f1d6f))
* Tuning screen ([84b8cbc](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/84b8cbcf2026814b286f239cf65e0dccd2bed5be))
* Tuning screen with strategy choice and parameter sliders ([d93eb9a](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/d93eb9a3ed72d21ed4645be785bf06d009cea71b))
* Tuning service ([f0a3e13](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/f0a3e1396d4e764bb4a290534cda818e9f5ae136))


### Bug Fixes

* Always end arm holds and stick gestures; one mode command at a time ([27e7e30](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/27e7e308719c042ad56712e347fcb9dcfcb2a0db))
* Bounded read-back for mode commands; one command in flight ([ca7e124](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/ca7e124de7f24ebd2621dcff33e67641483e90e3))
* Cancel tuning work on each load and link loss; clear stale messages ([f87bee0](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/f87bee0ed6183736fc0ab5af8cb1990cfa247d90))
* Close the old link after the join and never cancel a disconnect ([9817d5d](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/9817d5d2da53c8268e9594842e1879cfa8ed347b))
* Confine link work and order link handover ([555c8d8](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/555c8d8447f4c67cd401ad2063c003fa55184d66))
* Demo notification buffer, completion on loss, codec constants; more demo tests ([c97a3d2](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/c97a3d236f2b83168b6a6f67a854fffb7544209c))
* Fold banner state in one pass; drop late clear replies; mark M5 done ([a1128a7](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/a1128a745019e3f07db344e83c323761704c513c))
* Guard empty permission results, keep the nav graph stable, dark system bars ([6062e05](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/6062e0579e6ed6f900a938729a46e0c05f853843))
* Kebab-case listing folder for ls-lint ([c4b927f](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/c4b927fbb830563ae1bc20ecd0ca27647365175f))
* Keep typed calibration values on refusal; show a refused Calibrate ([c335413](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/c3354131d91cecdcf2b8912f38d4f1651a4b1d40))
* Latch driving until release and stop on end of notifications ([705d7f7](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/705d7f75b1c32c488d465e993e1cf701469f9e83))
* One end action, drawn signal bars, MTU named only when it is the cause ([b1548dd](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/b1548dd80c0728ef222088b92479951448e88279))
* Order lint reason before KDoc ([fea55d0](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/fea55d0a6128193c2a11937e933763014144512d))
* Report link loss mid-request and hold the queue when cancelled ([f7255da](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/f7255da71878a2b8c01f9d5f99e702dfa0142cae))
* Serialise tuning operations and check the robot's counts ([00b8dda](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/00b8dda514ee48d586fb8f1567db287b5f456b66))
* Subscribe to mode before the first read; disable failed features ([646a48f](https://github.com/embedded-pro/e-inverted-pendulum-app/commit/646a48fc3e7fd2a3892927b4f05a5556a406bc09))
