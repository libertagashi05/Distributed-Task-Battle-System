@echo off
title TASK SERVICE
cd /d "%~dp0"
REM Example: run-task.bat --host 192.168.1.10
java -jar taskbattle.jar task %*
