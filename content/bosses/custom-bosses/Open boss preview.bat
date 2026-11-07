@echo off
rem Starts the NPC editor and opens its boss preview (animations, reloads itself after each bake). Close this window to stop it.
setlocal
set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot"
pushd "C:\Users\cjeas\Desktop\OpenRune-Server"
start "" cmd /c "timeout /t 25 /nobreak >nul & start http://localhost:8096/preview"
call gradlew.bat :tools:npc-editor:runEditor --console=plain -q
popd
pause
