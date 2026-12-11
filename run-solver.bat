@echo off
title SOLVER
cd /d "%~dp0"
REM Example: run-solver.bat --host 192.168.1.10 --name Alice
java -jar taskbattle.jar solver %*
