@echo off
setlocal
cd /d "%~dp0"

set "PYW="
where pythonw >nul 2>&1 && for /f "delims=" %%I in ('where pythonw') do set "PYW=%%I"
if not defined PYW if exist "%LOCALAPPDATA%\Programs\Python\Python313\pythonw.exe" set "PYW=%LOCALAPPDATA%\Programs\Python\Python313\pythonw.exe"
if not defined PYW if exist "%LOCALAPPDATA%\Programs\Python\Python312\pythonw.exe" set "PYW=%LOCALAPPDATA%\Programs\Python\Python312\pythonw.exe"

if defined PYW (
    start "" "%PYW%" "%~dp0task_widget.py"
    exit /b 0
)

echo Python 3 was not found.
pause
exit /b 1
