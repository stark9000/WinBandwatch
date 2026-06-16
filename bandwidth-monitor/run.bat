@echo off
setlocal

REM ---- Find java.exe ----
REM Try JAVA_HOME first, then fall back to PATH

set "JAVA_EXE="

if not "%JAVA_HOME%"=="" (
    REM Strip trailing \bin if present
    if /i "%JAVA_HOME:~-4%"=="\bin" set "JAVA_HOME=%JAVA_HOME:~0,-4%"
    if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
)

if "%JAVA_EXE%"=="" (
    where java >nul 2>&1
    if not errorlevel 1 set "JAVA_EXE=java"
)

if "%JAVA_EXE%"=="" (
    echo ERROR: java.exe not found.
    echo Set JAVA_HOME or add Java to PATH.
    pause
    exit /b 1
)

REM ---- Check required files ----
if not exist lib\bandwidth.dll (
    echo ERROR: lib\bandwidth.dll not found. Run build.bat first.
    pause
    exit /b 1
)
if not exist bin\com\monitor\Main.class (
    echo ERROR: bin\com\monitor\Main.class not found. Run build.bat first.
    pause
    exit /b 1
)

echo Starting Bandwidth Monitor...
echo   java    : %JAVA_EXE%
echo   DLL     : lib\bandwidth.dll
echo   Class   : com.monitor.Main
echo.

"%JAVA_EXE%" -Djava.library.path=lib -cp bin com.monitor.Main

if errorlevel 1 (
    echo.
    echo ERROR: Java exited with an error. See output above.
    pause
)

endlocal