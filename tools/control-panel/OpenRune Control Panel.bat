@echo off
rem Opens the OpenRune control panel. Needs a JDK 21 or newer and nothing else.
setlocal
set "HERE=%~dp0"
set "JAVAW="
for /d %%D in ("C:\Program Files\Eclipse Adoptium\jdk-21*") do if exist "%%D\bin\javaw.exe" set "JAVAW=%%D\bin\javaw.exe"
if not defined JAVAW if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javaw.exe" set "JAVAW=%JAVA_HOME%\bin\javaw.exe"
if not defined JAVAW for /f "delims=" %%J in ('where javaw 2^>nul') do if not defined JAVAW set "JAVAW=%%J"
if not defined JAVAW (
  echo No Java found. Install JDK 21 from https://adoptium.net and try again.
  pause
  exit /b 1
)
start "" /b "%JAVAW%" "-Dpanel.home=%HERE%." -Dfile.encoding=UTF-8 --source 21 "%HERE%ControlPanel.java" > "%HERE%panel.log" 2>&1
