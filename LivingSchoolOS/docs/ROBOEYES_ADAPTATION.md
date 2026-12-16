# RoboEyes behavior adaptation

## Native Robot Mode renderer

`RobotEyesView.java` is a separate hardware-accelerated Android Canvas renderer. It independently reproduces the visible behavior described by RoboEyes `drawEyes()`: interpolated rounded eye geometry, eyelid masks for tired/angry/happy moods, autoblink timing, randomized idle repositioning, curiosity/outer-eye emphasis, horizontal confusion shiver and vertical laughing shiver. It uses frame-rate-independent exponential smoothing and Android anti-aliasing. Character Mode remains a separate `FaceView` and never receives robot-eye overlays.

Robot Mode is selectable from the local interaction lab. The lab exposes all character states plus eight directional gaze controls. It is installed locally on the HONOR tablet for visual approval; no release publication was performed.

Repository reviewed: https://github.com/FluxGarage/RoboEyes

RoboEyes is an Arduino/Adafruit GFX OLED library distributed under GPL-3.0. Its public behavior model includes a frame-limited `update()` loop, smoothed target/current eye geometry, mood setters, directional positioning, curiosity, randomized autoblinking, randomized idle repositioning, and one-shot blink/confused/laugh behavior.

LivingSchoolOS does not copy or link RoboEyes source. `EyeAnimationController.java` is an independent Android implementation of the behavioral ideas, adapted for the textured Concept 03 rig rather than OLED rounded rectangles. It owns mood, gaze target smoothing, curiosity asymmetry, sleep/surprised openness, autoblink timing, double-blink timing and idle motion. The existing `FaceView` remains responsible for textured rendering.

If RoboEyes source is ever directly incorporated or translated into a distributed build, GPL-3.0 obligations must be reviewed and satisfied, including preserving notices, providing the license and corresponding source, marking modifications, and licensing the covered work under GPL-3.0. The current independent controller avoids incorporating that code.

## Current verification

The controller build succeeds with the existing project-local Gradle environment and installs on HONOR `REVIEW_DEVICE`. Final physical screenshot: `screenshots/device/roboeyes-visible-final.png`. Fresh 8-second presentation sample: 76,985 KiB PSS; 734 frames; 1 janky frame (0.14%); 90th percentile 10 ms; 95th percentile 11 ms; 99th percentile 13 ms; 0 missed vsync; GPU 90th percentile 4 ms. No fatal exception appeared in the sampled logcat output. Thermal endurance and every emotional transition still need a longer scripted test pass.
