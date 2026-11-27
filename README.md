# KeyMapper

BlueStacks-style keymapping for Android. Map keyboard / gamepad keys to on-screen touches.

## Get the APK (no Android Studio needed)
Go to the **Actions** tab -> latest *Build APK* run -> download **KeyMapper-debug-apk** (zip) -> unzip -> install `app-debug.apk` on your phone.

## Roadmap
- [x] Step 1: Accessibility service taps a point when a key is pressed
- [ ] Step 2: Save many key -> (x, y) mappings (JSON / Room)
- [ ] Step 3: Draggable overlay editor to place buttons visually
- [ ] Step 4: Per-game profiles
- [ ] Step 5: Joystick (WASD -> held, moving touch)

## Use
1. Install the APK, open the app, tap "Enable KeyMapper service", turn it on.
2. Connect a Bluetooth/USB keyboard, press F.

## Warning
Some games detect injected input and may ban accounts. Use at your own risk.
