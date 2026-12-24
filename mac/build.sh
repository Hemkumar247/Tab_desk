#!/bin/sh
# Builds the Dock app next to this script and installs it in ~/Applications.
set -e
cd "$(dirname "$0")"
APP="TabDesk.app"
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp Info.plist "$APP/Contents/Info.plist"
swiftc -O -o "$APP/Contents/MacOS/TabDesk" main.swift
if [ -f AppIcon.icns ]; then
    cp AppIcon.icns "$APP/Contents/Resources/AppIcon.icns"
fi
codesign --force --sign - "$APP"
mkdir -p "$HOME/Applications"
rm -rf "$HOME/Applications/TabDesk.app"
cp -R "$APP" "$HOME/Applications/TabDesk.app"
echo "built $HOME/Applications/TabDesk.app"
