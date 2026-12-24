#!/bin/sh
# Starts TabDesk again, for example after a restart. Keep the window open; Ctrl+C stops it.
cd "$(dirname "$0")" && exec venv/bin/python server.py
