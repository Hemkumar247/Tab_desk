# Handoff

Packed up on 2026-12-24. The Mac install was removed after this branch was pushed. GitHub is the copy to start from.

Branch: `mac-app` on https://github.com/Hemkumar247/Tab_desk

`main` is the stock app. This branch adds the Mac Dock app, the Grok row on the Agents card, and the show-on-tablet switches.

## Start again

```sh
git clone -b mac-app https://github.com/Hemkumar247/Tab_desk.git ~/Downloads/tabdesk
cd ~/Downloads/tabdesk
sh setup.sh --no-autostart
sh mac/build.sh
```

`config.json` is not in git. Setup creates a new PIN and hook token. Pair the tablet again from http://127.0.0.1:8765/pair . The old pairing on the Galaxy Tab 4 will say it needs pairing again.

`sh mac/build.sh` installs `~/Applications/TabDesk.app`. The top switch starts and stops `server.py`. The tablet shows Connected or Not reachable to match. Quit does not change the switch.

`mac/main.swift` has the project path set to `/Users/hemkumar/Downloads/tabdesk`. Change `root` if the clone lives somewhere else, then build again.

Turn the Dock switch off and on after a code change so the server reloads.

## What this branch adds

- `mac/`: Dock app, plus Show on the tablet for weather, calendar, now playing, shortcuts, the Grok session, recent files, and finished work. The app reads and writes `http://127.0.0.1:8765/api/show`. Flags live in `config.json` under `extras.show`. Missing flags mean on.
- `link.py` `grok_loop`: the newest `~/.grok/sessions/*/*/summary.json` touched in the last 30 minutes is one Agents event, id `grok-live`.

The installed tablet always draws the clock, Agents, system, files, and music cards. The switches only clear details that app already leaves blank. A new card needs a new tablet build. USB install does not work on this Galaxy Tab 4 (SM-T231, Android 4.4, no wireless debugging).

## Left on the Mac

Nothing for this project. Removed the Downloads clone, `~/TabDesk`, `~/TabDesk.zip`, the Dock app, the Dock icon, the server on port 8765, and the TabDesk entries in Claude Code settings. Homebrew Python and the Android SDK were left in place.

Do not commit `config.json`, `venv/`, or `tabdesk.log`. Do not print the PIN, device keys, or hook token.
