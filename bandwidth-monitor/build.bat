@echo off
REM ============================================================
REM  build.bat  —  Build script for Windows JNI Bandwidth Monitor
REM  Requirements: JDK 8, MinGW-w64 (gcc on PATH)
REM ============================================================

setlocal

REM ---- Verify JAVA_HOME is set ----
if "%JAVA_HOME%"=="" (
    echo ERROR: JAVA_HOME is not set.
    echo.
    echo Set it before running this script, e.g.:
    echo   set JAVA_HOME=C:\Program Files\Java\jdk1.8.0_162
    echo   build.bat
    echo.
    echo Your installed JDKs are usually under C:\Program Files\Java\
    pause
    exit /b 1
)

REM ---- Auto-fix: strip trailing \bin if present ----
REM     (common mistake: JAVA_HOME=C:\...\jdk1.8.0_162\bin)
if /i "%JAVA_HOME:~-4%"=="\bin" (
    set "JAVA_HOME=%JAVA_HOME:~0,-4%"
    echo NOTE: Stripped trailing \bin from JAVA_HOME automatically.
)

echo JAVA_HOME = %JAVA_HOME%

REM ---- Verify javac is reachable ----
if not exist "%JAVA_HOME%\bin\javac.exe" (
    echo.
    echo ERROR: javac.exe not found at %JAVA_HOME%\bin\javac.exe
    echo.
    echo JAVA_HOME must point to the JDK root, NOT the bin subfolder.
    echo.
    echo   WRONG : C:\Program Files\Java\jdk1.8.0_162\bin
    echo   RIGHT : C:\Program Files\Java\jdk1.8.0_162
    echo.
    echo Fix it then re-run:
    echo   set JAVA_HOME=C:\Program Files\Java\jdk1.8.0_162
    echo   build.bat
    pause
    exit /b 1
)

REM ---- Verify gcc ----
where gcc >nul 2>&1
if errorlevel 1 (
    echo ERROR: gcc not found on PATH.
    echo.
    echo Install MinGW-w64 via MSYS2:
    echo   1. Download from https://www.msys2.org
    echo   2. In MSYS2 terminal run: pacman -S mingw-w64-x86_64-gcc
    echo   3. Add to PATH: C:\msys64\mingw64\bin
    pause
    exit /b 1
)

echo gcc = ok
gcc --version

REM ---- Verify bitness match ----
gcc -dumpmachine 2>nul | findstr "x86_64" >nul
if errorlevel 1 (
    echo WARNING: gcc does not appear to be x86_64.
    echo If your JVM is 64-bit the DLL must also be 64-bit.
    gcc -dumpmachine
    echo.
)

echo.
echo [1/4] Compiling Java sources...
if not exist bin mkdir bin
"%JAVA_HOME%\bin\javac.exe" -source 8 -target 8 -d bin src\com\monitor\*.java
if errorlevel 1 (
    echo.
    echo ERROR: Java compilation failed. See errors above.
    pause
    exit /b 1
)
echo       Done.

echo.
echo [2/4] Generating JNI header (javah)...
if not exist native mkdir native
"%JAVA_HOME%\bin\javah.exe" -classpath bin -d native com.monitor.NativeBridge
if errorlevel 1 (
    echo.
    echo ERROR: javah failed. Check NativeBridge.class was built in step 1.
    pause
    exit /b 1
)
echo       Done.  native\com_monitor_NativeBridge.h generated.

echo.
echo [3/4] Compiling DLL with MinGW gcc...
if not exist lib mkdir lib
gcc -shared -o lib\bandwidth.dll native\NativeBridge.c ^
    -I "%JAVA_HOME%\include" ^
    -I "%JAVA_HOME%\include\win32" ^
    -liphlpapi ^
    -lws2_32 ^
    -Wl,--kill-at ^
    -static-libgcc
if errorlevel 1 (
    echo.
    echo ERROR: DLL compilation failed. Common causes:
    echo   - jni.h not found: verify %JAVA_HOME%\include exists
    echo   - iphlpapi not found: make sure you have MinGW-w64 not MinGW-w32
    pause
    exit /b 1
)
echo       Done.  lib\bandwidth.dll created.

echo.
echo [4/4] Verifying DLL exports...
where objdump >nul 2>&1
if errorlevel 1 (
    echo       WARNING: objdump not found, skipping export check.
    echo       Install with: pacman -S mingw-w64-x86_64-binutils
) else (
    objdump -p lib\bandwidth.dll | findstr "Java_"
    if errorlevel 1 (
        echo       WARNING: No Java_ exports found in DLL.
        echo       The --kill-at flag may not have worked. Try rebuilding.
    ) else (
        echo       Exports look good.
    )
)

echo.
echo ============================================================
echo  Build complete!
echo.
echo  Run with:
echo    java -Djava.library.path=lib -cp bin com.monitor.Main
echo.
echo  Or just double-click run.bat
echo ============================================================
pause
endlocal