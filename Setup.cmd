@echo off
title TabDesk setup
cd /d "%~dp0"
if not exist setup.py (
  echo Please extract the zip first: right-click TabDesk.zip, Extract All. Then open Setup.cmd again.
  pause
  exit /b 1
)
set PY=
py -3 --version >nul 2>nul && set PY=py -3
if not defined PY python --version >nul 2>nul && set PY=python
if not defined PY (
  echo TabDesk needs Python, which is not installed.
  choice /m "Install Python 3.12 now"
  if errorlevel 2 exit /b 1
  winget install -e --id Python.Python.3.12
  echo Now close this window and open Setup.cmd again.
  pause
  exit /b
)
%PY% setup.py --start
echo.
echo If Windows Firewall asks, allow Python so the tablet can connect.
pause
