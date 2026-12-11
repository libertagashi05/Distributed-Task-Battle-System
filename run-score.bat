@echo off
title SCORE SERVICE
cd /d "%~dp0"
REM Example: run-score.bat --host 192.168.1.10
java -jar taskbattle.jar score %*
