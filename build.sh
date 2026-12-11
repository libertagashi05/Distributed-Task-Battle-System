#!/bin/sh
# Compiles all services into taskbattle.jar (needs JDK 17 or newer) - for macOS / Linux laptops
cd "$(dirname "$0")" || exit 1
rm -rf out && mkdir out
javac -encoding UTF-8 -d out -sourcepath src src/taskbattle/Launcher.java || { echo "BUILD FAILED"; exit 1; }
jar cfe taskbattle.jar taskbattle.Launcher -C out . || { echo "JAR FAILED"; exit 1; }
echo "BUILD OK -> taskbattle.jar"
