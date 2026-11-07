@echo off
rem Prints the colours a model uses, for the recolour = [...] line of a boss file.
rem Usage: "List model colours.bat" 27683 27681   (model ids: see model1=, model2= in osrs-dumps\dump.npc)
setlocal
set "JDK=C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot\bin"
set "JAR=C:\Users\cjeas\Desktop\OSRS-Map-Editor\target\osrs-map-editor-1.0.0-shaded.jar"
set "OUT=%TEMP%\custom-bosses-tools"
if not exist "%OUT%" mkdir "%OUT%"
"%JDK%\javac" -d "%OUT%" -cp "%JAR%" "%~dp0tools\ModelColours.java" || goto end
"%JDK%\java" -cp "%JAR%;%OUT%" ModelColours "C:\Users\cjeas\Desktop\OpenRune-Server\.data\cache\LIVE" %*
:end
pause
