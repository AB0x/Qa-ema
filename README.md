# Qaema · قائمة

Shared lists for two Android phones, or more. What one person writes or ticks shows up on the other phone.

**[Download the latest APK](https://github.com/AB0x/Qa-ema/releases/download/latest/Qaema.apk)** (Android 10 or later). Install it on both phones.

## Connecting two phones

1. On the first phone, tap **Share lists**. It shows a square code.
2. On the second phone, tap **Share lists**, then **Scan their code**. If you are not together, use **Send the code** and type it instead.

You do this once. Lists that were already on either phone are combined.

## Using it

- Tap an item to tick it. The three dots open the details, where you can add an amount or note.
- Drag the two lines at the end of a row to move the item. Holding the words and dragging works too. The new order shows on both phones.
- **Text and spacing**, in a list's menu and on the first screen, sets how tight the rows are, the text size and the text color. Each phone has its own.
- Write something that was ticked before and it comes back, instead of appearing twice.
- Paste several lines, or share text from WhatsApp to Qaema, and each line becomes an item.
- Everyone has an ink colour. The box shows who added an item and the tick shows who ticked it.
- The line at the top says how far your changes have got: with the other person, waiting online, or not sent yet.

The app follows the phone's language, Arabic or English. On Android 13 or later you can choose it for this app alone in Android's settings.

## How changes travel

| Path | Needs | Notes |
|---|---|---|
| Internet | Any connection | The phones do not have to be online together |
| Wi-Fi | The same Wi-Fi or hotspot, even without internet | Both apps open, or **Stay connected** on |
| Bluetooth | Nothing else, within about 10 m | Both apps open, or **Stay connected** on |

With the app closed, it checks the internet about every 15 minutes and tells you what was added. Android may delay this to save battery. Turn on **Stay connected** under Sharing to hear within seconds, at the cost of some battery and a small permanent notification.

## When both people edit at once

Every value carries the time it was set and the newest one wins, separately for the text, note, tick, position and deletion. So renaming on one phone and ticking on the other keeps both. Phones exchange whole copies, and merging gives the same result in any order, so a lost message does no harm. Clock differences are corrected. If someone adds to a list that was just deleted elsewhere, the list comes back.

## Privacy

Lists are locked on the phone with AES-256 before they leave it, using a key grown from the 12-character code. Anyone who has the code can read and change the lists, so share it privately.

Two free public MQTT relays carry the locked copies: broker.hivemq.com keeps the newest copy until the other phone fetches it, and broker.emqx.io only passes copies along while both phones are online. They see internet addresses, times and rough sizes, but not what is in the lists. They are free services that promise no uptime. You can set your own MQTT server under Sharing, the same one on both phones.

**Stop sharing** wipes this phone's copy from the relays when it is online, and the next connection uses a new code.

## For developers

- `core/` is plain Kotlin: the lists and merging (`Book`), message format (`Wire`), encryption (`Secret`), relay client (`Relay`), Wi-Fi (`Lan`), direct links (`Link`)
- `device/` is Bluetooth, storage, background work and the `Engine` that joins them
- `ui/` is the screens, in Compose

`ci/kt.sh` compiles and tests the core without an Android SDK. Every push builds the app and drives it on two emulated phones (`ci/pair.py`): connecting, internet, Bluetooth only, edits made apart, notifications and Arabic. A push to `main` that passes is released. Put `[check]` in the commit message to skip the release, or `[long]` to also wait for the 15-minute background check.

The signing key is in this repository so that every build installs over the last one. Install the app only from this repository's releases.

IBM Plex Sans Arabic: SIL Open Font License 1.1.
