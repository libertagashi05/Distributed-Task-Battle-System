@echo off
REM Compiles all services into taskbattle.jar (needs JDK 17 or newer)
cd /d "%~dp0"
if exist out rmdir /s /q out
mkdir out
javac -encoding UTF-8 -d out -sourcepath src src\taskbattle\Launcher.java
if errorlevel 1 (
  echo BUILD FAILED
  exit /b 1
)
jar cfe taskbattle.jar taskbattle.Launcher -C out .
if errorlevel 1 (
  echo JAR FAILED
  exit /b 1
)
echo.
echo BUILD OK  -^>  taskbattle.jar
