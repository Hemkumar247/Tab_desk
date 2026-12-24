#!/bin/sh
# Sets TabDesk up on a Mac or Linux and starts it. Safe to run again.
cd "$(dirname "$0")" || exit 1
if ! python3 -c 'import sys; sys.exit(sys.version_info < (3, 9))' 2>/dev/null; then
  echo "TabDesk needs Python 3.9 or newer. Get it from https://www.python.org/downloads/ and run this again."
  exit 1
fi
if [ ! -x venv/bin/python ] && ! python3 -m venv venv; then
  rm -rf venv
  echo "Python could not make its own folder here. On Ubuntu or Debian run: sudo apt install python3-venv"
  exit 1
fi
exec venv/bin/python setup.py --start "$@"
