# BT Keyboard

Phone act as Bluetooth keyboard for PC / Mac / tablet / TV.

## Build

1. Install Android Studio.
2. Open this folder (`BtKeyboard`). Let Gradle sync.
3. Plug phone (USB debug on). Press Run.

Needs Android 9+ (API 28). Phone must support Bluetooth HID device role
(most do; a few brands block it).

## Use

1. Open app, allow Bluetooth permission.
2. Tap "Make phone visible". On PC, pair with the phone.
3. Pick PC in list, tap Connect (or PC connects itself). Status says "Connected".
4. Pick mode.

### Live type
Type in the box. Every key goes to PC. Buttons: Enter, Bksp, Tab, Esc, arrows.
Clear wipes the box only (nothing sent).

### Clipboard
Copy text anywhere, open app, tap "Load clipboard". Edit if you want.
- Direct type: fastest, no pause.
- Human type: set WPM (20-120) and mistake %. App types extra letters,
  doubled letters, or wrong keys, then backspaces and fixes. Adds pauses
  after punctuation, newline, and random "think" gaps.

Tap Start. You get 3 seconds to click the target box on the PC. Stop cancels.
Keep app open on screen while typing.

## Limits

- PC keyboard layout must be US English. Chars come as key positions.
- Supports all US keyboard chars: letters, digits, symbols, space, Tab, newline.
  Smart quotes, long dashes, "..." char, and non-breaking space are swapped for plain ones.
- Letters outside US keyboard (emoji, accents, Hindi, etc.) have no key and are skipped.
  App tells you how many.
