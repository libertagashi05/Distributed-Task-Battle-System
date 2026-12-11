@echo off
REM Starts every service on THIS laptop, each in its own window (for a quick test before using 2-3 laptops).
cd /d "%~dp0"
if not exist taskbattle.jar call build.bat
start "GATEWAY" cmd /k java -jar taskbattle.jar gateway
timeout /t 2 /nobreak >nul
start "SCORE SERVICE" cmd /k java -jar taskbattle.jar score --host localhost
timeout /t 2 /nobreak >nul
start "SOLVER Alice" cmd /k java -jar taskbattle.jar solver --host localhost --name Alice
start "SOLVER Bot" cmd /k java -jar taskbattle.jar solver --host localhost --name Bot --auto
timeout /t 2 /nobreak >nul
start "TASK SERVICE" cmd /k java -jar taskbattle.jar task --host localhost
start "SCOREBOARD GUI" javaw -jar taskbattle.jar gui --rmi-host localhost
