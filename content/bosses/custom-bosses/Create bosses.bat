@echo off
rem Turns every boss file in src\main\resources\custom-bosses into a real NPC (look, stats,
rem drops, spawn) and rebuilds the cache. Restart the server afterwards.
setlocal
set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot"
set "JAVA_TOOL_OPTIONS=-Dopenrune.cs2.bundles=file:///C:/Users/cjeas/AppData/Roaming/openrune/cs2-local/"
pushd "C:\Users\cjeas\Desktop\OpenRune-Server"
call gradlew.bat :content:bosses:custom-bosses:custom-bosses-pack:createBosses --console=plain -q
if errorlevel 1 goto failed
echo.
echo Rebuilding the cache (about 2 minutes)...
call gradlew.bat :or-cache:mergePluginGamevals :or-cache:buildCache --console=plain -q
if errorlevel 1 goto failed
echo.
echo Done. Restart the server, then type ::boss ^<name^> in game.
popd
pause
exit /b 0
:failed
echo.
echo Something went wrong - see the messages above.
popd
pause
exit /b 1
