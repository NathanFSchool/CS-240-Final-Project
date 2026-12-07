@echo off
setlocal
pushd "%~dp0"
if errorlevel 1 goto folder_error
if not exist "MARS-Live.jar" goto missing_jar
set "MARS_JAVA=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "MARS_JAVA=%JAVA_HOME%\bin\java.exe"
"%MARS_JAVA%" -jar "MARS-Live.jar"
set "MARS_RC=%ERRORLEVEL%"
if "%MARS_RC%"=="0" goto finished
echo.
echo MARS needs a desktop Java installation, version 8 or newer.
echo If your class JAR opens by double-clicking, try double-clicking MARS-Live.jar.
pause
:finished
popd
exit /b %MARS_RC%
:missing_jar
echo Extract the complete ZIP, then open Run-MARS.cmd beside MARS-Live.jar.
pause
popd
exit /b 1
:folder_error
echo Could not open the folder containing this launcher.
pause
exit /b 1
