# DualSense Mobile

Android phone as a virtual DualSense-style controller, plus a Windows receiver (later phases).

## Build (GitHub)
1. Upload all files keeping the same folders.
2. Open the Actions tab, run "Build APK".
3. Download the artifact DualSense-APK and install the APK.

## Phase 1 (this version)
Working: face buttons, 8-way sliding D-pad, two analog sticks (deadzone, exponential curve,
double-tap-and-hold for L3/R3), L1/R1, analog L2/R2 with tension wall and haptic click, Create,
Options, PS, L3/R3 buttons, mic mute toggle with orange glow, immersive landscape, edge-gesture
exclusion, release of all inputs on pause. Output state: ControllerState (buttons bitmask,
sticks -1..1 with +Y up, triggers 0..1).

Not built yet: touchpad, gyro, lightbar, networking and QR pairing, Windows companion,
Bluetooth HID, USB, audio, layout editor, profiles, macros, themes, floating stick mode.
Haptics use the phone's single motor; there are no separate DualSense-style haptic channels.
