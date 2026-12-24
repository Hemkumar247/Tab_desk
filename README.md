# rewind_Android: TabDesk

Give your old Android phone or tablet a new job. TabDesk turns it into a small helper for your desk that you can carry around.

- **Answer Claude Code** (and OpenCode) from the tablet: tap Allow or Deny, or pick an answer.
- **Send files** to it from any phone or computer, and read them there. PDF, Word, Excel and PowerPoint work.
- **See your computer's load:** CPU, memory, disk, network.
- **Control your computer:** play, pause, volume, lock, and your own shortcut buttons.
- **Play YouTube Music** while the home screen or a dim clock is showing.

<img src="docs/home.jpg" width="560" alt="The TabDesk home screen, and a Claude Code request with Deny and Allow">

## What you need

- A computer: **Windows, Mac or Linux**.
- An old phone or tablet with **Android 4.4 to 13**. Android 14 and newer refuse to install it.
- Both on the **same Wi-Fi**.

No account is needed.

## Step 1: Set up your computer

### Windows
1. **[Download TabDesk.zip](https://github.com/Hemkumar247/rewind_Android/releases/latest/download/TabDesk.zip)**
2. Right-click it, choose **Extract All**, and extract it to a folder you will keep.
3. Open the **TabDesk** folder and double-click **Setup.cmd**.
   - Windows may warn about a downloaded file. Choose **More info**, **Run anyway**.
   - If Python is missing, Setup offers to install it. Then open Setup.cmd once more.
   - If the firewall asks, choose **Allow**.

### Mac or Linux
Open **Terminal**, paste this line and press Enter:

```sh
cd ~ && curl -L -o TabDesk.zip https://github.com/Hemkumar247/rewind_Android/releases/latest/download/TabDesk.zip && python3 -m zipfile -e TabDesk.zip . && sh TabDesk/setup.sh
```

- If a Mac offers to install the "command line developer tools", accept, wait for it to finish, and paste the line again.
- If the Mac asks about incoming connections, choose **Allow**.

A page now opens in your browser. It shows your computer's address, for example `http://192.168.1.20:8765`. Leave it open.

## Step 2: Install the app on your phone or tablet

1. Open its browser and type the address from that page with **/get** at the end, for example `http://192.168.1.20:8765/get`
2. Tap **Download the app** and open the file.
3. If Android blocks it, allow installs from this source (on old versions: Settings, Security, **Unknown sources**) and try again.
4. Newer versions say the app was made for an older Android. Tap **OK** or **Continue**.

## Step 3: Pair them

1. On the tablet, open **TabDesk** and tap **Add computer**.
2. Tap your computer's name. Both screens now show a **number**.
3. If the numbers match, click **Allow** on the computer.

<img src="docs/pair.jpg" width="760" alt="The computer and the tablet show the same number, 90. Click Allow on the computer.">

Done. You do this once per computer.

## Add another computer

Laptop, PC or Mac, it works the same way: do **Step 1** on the new computer, then **Step 3** on the tablet. One tablet can be paired with many computers.

Shortcut: open `/get` of a computer that already has TabDesk on the new one, and copy the line shown there.

## Every day

| I want to | Do this |
|---|---|
| Answer Claude Code | Tap the red card on the tablet |
| Send a file from a phone | On the tablet open **Files**, scan the QR code |
| Send a file from a computer | Open `http://ADDRESS:8765/files`, drop the file there. The PIN is asked once |
| Use it as the home screen | Press Home, choose **TabDesk Home**, **Always** |
| Play music | Tap **YouTube Music** on the TabDesk home screen |
| Keep music on, screen dark | Tap **Dim**. Double tap to go back |
| Add shortcut buttons, weather, calendar | On the computer open `http://127.0.0.1:8765/settings` |
| Get a message when a job ends | In the TabDesk folder: `python notify.py --run npm test` |

<img src="docs/files.jpg" width="460" alt="The Files page: choose or drop files, or scan the QR code with a phone">

The song picture and buttons on the dim screen need one permission: Android's Settings, Security, **Notification access**, TabDesk.

## Start it again after a restart

Setup asks if TabDesk should start by itself. If you said no:

- **Windows:** open **Start TabDesk.cmd**
- **Mac or Linux:** run `sh ~/TabDesk/start.sh`

## If something does not work

| Problem | Try this |
|---|---|
| The tablet finds no computer | Check that both are on the same Wi-Fi, then tap **Type an address** and enter the address without `http://` and `:8765`. Guest and office Wi-Fi often block this |
| Still not found on Windows | Set your Wi-Fi to **Private network** in Windows settings, and allow Python in the firewall |
| "Nobody clicked Allow" | Open `http://127.0.0.1:8765/pair` on the computer and try again |
| Home, power or volume button is broken | Use the small round button at the screen's edge. To wake the tablet: move it, plug in its charger, or press **Wake it** on the Files page |
| Music stops when the screen turns off | Old Android does this. Use **Dim** instead |
| Buttons on the phone do nothing on Linux | Install `playerctl` |

## Remove it

- **Computer:** run `python setup.py --remove` in the TabDesk folder (Mac and Linux: `venv/bin/python setup.py --remove`), restart, then delete the folder.
- **Tablet:** switch TabDesk off under Settings, Security, **Device administrators**, then uninstall it.

## Safety

- Use it only on Wi-Fi you trust. Requests are signed, so others cannot fake them, but they are not encrypted.
- Never share `config.json`. It holds your PIN and keys.
- The QR code opens the files only, never your approvals.
- Setup adds TabDesk to Claude Code's settings and keeps a backup of them.

## What was tested

- **On real devices:** a Samsung Galaxy Tab 4 (Android 4.4.2) with a Windows 11 laptop.
- **Automatically, on every change:** setup, pairing, requests and files on Windows, Mac and Linux. The app itself is paired and used on emulators with Android 6, 10 and 13.
- **Not tested:** the media and lock buttons on Mac and Linux, and music on newer Android versions.

The pictures above come from an emulator.

## Build the app
- `app/build.sh` (Windows, Git Bash, a JDK). Put these in `build/sdk`: Google's build-tools 34 (`build-tools_r34-windows`), platform 19 (`android-19_r04`) and `r8.jar`.
- The first build creates your own signing key in `build/`. An app signed with a different key must be uninstalled first.
- `python app/art/make_art.py` draws the wallpaper, glass panels and icons (needs Pillow and numpy). For your own icons, put PNGs with the same names in `app/my-icons`.
- `python app/pack.py TabDesk.zip TabDesk.apk` makes the download for the Releases page.

The OpenCode part follows PhoneBox by Ersin KOC (MIT License), see NOTICE.txt.
