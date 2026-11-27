@echo off
setlocal EnableDelayedExpansion
REM ── Smart College Helpdesk — Launch Script ──────────────────────────────────

set JAVA_HOME=C:\Users\prana\.gradle\jdks\eclipse_adoptium-17-amd64-windows.2
set JAVAC=%JAVA_HOME%\bin\javac.exe
set JAVA=%JAVA_HOME%\bin\java.exe
set SRC=src
set OUT=out

echo.
echo ========================================================
echo   Smart College Helpdesk — Build ^& Run
echo ========================================================
echo.

REM ── Verify Java exists ──────────────────────────────────
if not exist "%JAVAC%" (
    echo [ERROR] javac not found at: %JAVAC%
    echo         Update JAVA_HOME in this script.
    pause & exit /b 1
)

REM ── Clean previous build ────────────────────────────────
if exist %OUT% (
    echo [0/2] Cleaning previous build...
    rmdir /s /q %OUT%
)
mkdir %OUT%

REM ── Compile ─────────────────────────────────────────────
echo [1/2] Compiling...
"%JAVAC%" --release 17 -encoding UTF-8 -d %OUT% -sourcepath %SRC% ^
    %SRC%\helpdesk\Main.java ^
    %SRC%\helpdesk\model\*.java ^
    %SRC%\helpdesk\core\*.java ^
    %SRC%\helpdesk\ui\*.java

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERROR] Compilation failed. See errors above.
    pause & exit /b 1
)
echo [OK] Compilation successful.

REM ── Run ─────────────────────────────────────────────────
echo [2/2] Launching GUI...
echo.
"%JAVA%" -cp %OUT% helpdesk.Main

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERROR] Application exited with error code %ERRORLEVEL%.
    pause
)