@echo off
cd /d "%~dp0"
REM Example: run-gui.bat --rmi-host 192.168.1.10
start "SCOREBOARD GUI" javaw -jar taskbattle.jar gui %*
