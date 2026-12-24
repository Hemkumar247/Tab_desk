# Handoff

Resume point for the Mac Dock app and the tablet show switches. The live checkout was returned to `main` after this branch was saved. This branch is the place to continue.

## Start here

```sh
cd ~/Downloads/tabdesk
git checkout mac-app
sh mac/build.sh
# Then turn the Dock app switch off and on, so the server reloads this branch.
```

`sh mac/build.sh` compiles `mac/main.swift` and installs `~/Applications/TabDesk.app`. Quit the running TabDesk window first if the install says the app is in use.

The server that the tablet talks to is `~/Downloads/tabdesk/server.py` on port 8765. The older copy in `~/TabDesk` must not be the process listening on that port. Login autostart is off.

## What this branch adds

- `mac/`: Dock app. The top switch starts and stops the server. The tablet shows Connected or Not reachable to match. Quit does not change the switch.
- Show on the tablet: weather, calendar, now playing, shortcuts, Grok session, recent files, and finished work. The Mac app reads and writes `http://127.0.0.1:8765/api/show`. Flags are stored in `config.json` under `extras.show`. Missing flags mean on.
- `link.py` `grok_loop`: the newest `~/.grok/sessions/*/*/summary.json` touched in the last 30 minutes is one Agents event, id `grok-live`.
- `.gitignore` ignores `tabdesk.log` and `mac/TabDesk.app/`.

The installed tablet always draws the clock, Agents, system, files, and music cards. The switches only clear details that app already leaves blank. A new card needs a new tablet build, and USB install does not work on this Galaxy Tab 4 (Android 4.4, no wireless debugging).

## While you were away

The working tree on this Mac was switched back to `main`, and the Dock app was rebuilt as the on/off switch only. The tablet is on stock TabDesk again: no show switches, and no Grok row, until you check out this branch and restart the server.

`config.json`, `venv/`, and `tabdesk.log` stay on disk and are not in git. Do not commit them. Do not print the PIN, device keys, or hook token.

Claude Code’s status line was pointed at `~/Downloads/tabdesk/notify.py`. Leave that path if this folder stays the live install.

## Checks

- `~/Applications/TabDesk.app` is the Dock app.
- Server log: `~/Downloads/tabdesk/tabdesk.log`. Healthy lines are `TabDesk on http://127.0.0.1:8765` and the Mac’s Wi-Fi address on the same port.
- Tablet: Galaxy Tab 4 SM-T231, already paired, same Wi-Fi as this Mac.
