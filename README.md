# rewind_Android: TabDesk

Turns an old Android phone or tablet (Android 4.4 and newer) into a desk tool you can carry around.

- **Agents:** answer Claude Code and OpenCode permission requests with Allow or Deny, and pick answers to Claude's questions, from every paired computer. Shows how much of your Claude limit is used.
- **Shortcut buttons:** run your own commands (build, test, open a project) with one tap.
- **Now playing, weather, calendar** on the home screen, and **alerts** from your scripts.
- **System:** CPU, memory, disk, network and the heaviest apps of each computer.
- **Files:** send files from any device on the Wi-Fi and read them in the browser. PDF, Word, Excel and PowerPoint work.
- **Remote:** play, pause, next, volume and lock.
- **YouTube Music** in the browser. On old tablets it pauses when you leave the page or the screen turns off.
- **Focus timer.**

## Start
1. Clone this repo on your computer (Windows, Mac or Linux with Python 3).
2. Download `TabDesk.apk` from this repo's **Releases** page into the same folder.
3. Run `Setup.cmd` (Windows) or `sh setup.sh`. On Windows, open `Start TabDesk.cmd` after each restart.
4. On the phone or tablet, open `http://ADDRESS:8765/get`, install the app, then follow **Add a computer** below.

Setup adds its hooks to Claude Code's settings (a backup is made). `python setup.py --remove` takes them out again.

Tested on one Samsung Galaxy Tab 4 (Android 4.4.2) with Windows 11. Mac, Linux and other devices are untested.

## Send files
- **Phone:** open **Files** on the tablet and scan the QR code. It gives access to the files only, never to approvals.
- **Computer:** open `http://ADDRESS:8765/files` (shown next to the QR code) and drop files on the page. The PIN is asked once per browser.

## Make it the home screen (recommended on old devices)
Press Home, choose **TabDesk Home**, then **Always**. It shows the clock, agents, system load, files, music and a short row of apps. To go back: Settings, Default applications, Home, clear it. The same cards are also available as normal widgets.

## Music on Home and on a dim clock
- Open YouTube Music from TabDesk and play. The floating button's **Home** keeps it playing; turning the screen off stops it.
- **Tap to dim the screen** (notification bar, floating button or Home) shows a black clock with the cover and song buttons. It follows the browser's own song notification, so pausing there pauses it here. Double tap to go back.
- The cover and buttons need Settings, Security, **Notification access**, TabDesk. Only the browser's song is read.

## Broken buttons?
- **Turn the screen on:** move or tap the tablet, plug its charger in or out, press **Wake it** on the Files page of any phone or computer, or send it a file. A new request also turns it on.
- **Home, volume, screen off:** use the small floating button at the screen's edge. Drag it up or down to move it.
- Both can be switched off at the bottom of the Agents screen. Watching for movement uses some battery while the screen is off.
- Before uninstalling TabDesk, switch it off under Settings, Security, Device administrators.

## Add a computer
1. On the new computer open `http://ADDRESS:8765/get` of a computer that already has TabDesk, copy the line shown there and run it.
2. On the tablet: **Agents**, **Add computer**, tap its name.
3. Click **Allow** on the computer if both show the same number. This is needed once per computer.

## Shortcuts, weather, calendar, alerts
- Open `http://127.0.0.1:8765/settings` on the computer. Shortcuts can only be changed there; the tablet can only press them.
- `python notify.py "Backup finished"` shows a message on the tablet. `python notify.py --run npm test` runs a command and tells you how it ended.

To see the PIN again, open `http://127.0.0.1:8765/pair` on that computer. To disconnect Claude Code: `python setup.py --remove`.

## Good to know
- Both devices must be on the same Wi-Fi, and that Wi-Fi must let devices see each other. Guest and office networks often do not.
- Requests and answers are signed, so others on the network cannot fake them, but the traffic is not encrypted. Pair and use it only on Wi-Fi you trust.
- OpenCode requests appear while its background service runs. By default OpenCode allows most actions without asking.
- Never share `config.json`: it holds the PIN and keys. The zip from `/get` leaves it out.

## Build the app
- `app/build.sh` (Windows, Git Bash, a JDK). Put these in `build/sdk`: Google's build-tools 34 (`build-tools_r34-windows`), platform 19 (`android-19_r04`) and `r8.jar`.
- The first build creates your own signing key in `build/`. An app signed with a different key must be uninstalled first.
- `python app/art/make_art.py` draws the wallpaper, glass panels and icons (needs Pillow and numpy). For your own icons, put PNGs with the same names in `app/my-icons`.

