@echo off
REM ── Smart College Helpdesk — Launch Script ──────────────────────────────────
REM Run from the SmartCollegeHelpdesk\ directory.
REM Compiles all sources then launches the Swing GUI.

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

if not exist %OUT% mkdir %OUT%

echo [1/2] Compiling...
for /f "delims=" %%f in ('dir /s /b %SRC%\*.java') do set SOURCES=%%f !SOURCES!
%JAVAC% --release 17 -encoding UTF-8 -d %OUT% -sourcepath %SRC% %SRC%\helpdesk\Main.java %SRC%\helpdesk\model\*.java %SRC%\helpdesk\core\*.java %SRC%\helpdesk\ui\*.java

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERROR] Compilation failed. Check the error messages above.
    pause
    exit /b 1
)

echo [2/2] Launching GUI...
echo.
%JAVA% -cp %OUT% helpdesk.Main
