# KeyMapper

BlueStacks-style keymapping for Android. Plug in a Bluetooth/USB keyboard and map keys to touches on any game or app.

## Download
Latest APK: https://github.com/zxt-dev/KeyMapper/releases/latest/download/KeyMapper.apk

## Features
- Visual editor: drag buttons anywhere on screen, live **X / Y** coordinates with crosshair
- Nudge buttons for pixel-perfect placement (1 px and 10 px steps) and exact X/Y entry in the app
- Button types: **Tap**, **Hold**, **Rapid tap** (auto-fire while key held), **Joystick** (WASD or any 4 keys, 8 directions)
- Multi-touch: move with the joystick and shoot at the same time
- Profiles per game, copy/paste as JSON to back up or share
- Key markers drawn over the game (can be turned off)
- Floating **KM** button to open the editor from inside any game
- Hotkey: **` (backtick)** pauses / resumes all mappings

## How to use
1. Install the APK, open KeyMapper, tap **Enable accessibility service** and turn it on.
2. Open the game, tap the floating **KM** button.
3. Add buttons (+ Tap / + Joystick / ...), drag them onto the game's on-screen controls.
4. Select a button, tap **Set key**, press the keyboard key. Tap **Save**.
5. Play. Press ` to pause.

## Build
GitHub Actions builds the APK on every push to `main` (Actions tab, or the Releases page).
Or open in Android Studio and run.

## Warning
Some games detect injected touches and may ban accounts. Use at your own risk.
