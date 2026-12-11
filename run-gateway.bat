@echo off
title GATEWAY
cd /d "%~dp0"
java -jar taskbattle.jar gateway %*
