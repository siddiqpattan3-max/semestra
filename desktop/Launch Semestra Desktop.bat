@echo off
setlocal
cd /d "%~dp0"

set "PYW="
where pythonw >nul 2>&1 && for /f "delims=" %%I in ('where pythonw') do set "PYW=%%I"
if not defined PYW if exist "%LOCALAPPDATA%\Programs\Python\Python313\pythonw.exe" set "PYW=%LOCALAPPDATA%\Programs\Python\Python313\pythonw.exe"
if not defined PYW if exist "%LOCALAPPDATA%\Programs\Python\Python312\pythonw.exe" set "PYW=%LOCALAPPDATA%\Programs\Python\Python312\pythonw.exe"
if not defined PYW if exist "%LOCALAPPDATA%\Programs\Python\Python311\pythonw.exe" set "PYW=%LOCALAPPDATA%\Programs\Python\Python311\pythonw.exe"

if defined PYW (
    start "" "%PYW%" "%~dp0semestra_desktop.py"
    exit /b 0
)

where python >nul 2>&1 && (
    python "%~dp0semestra_desktop.py"
    exit /b %errorlevel%
)
if exist "%LOCALAPPDATA%\Programs\Python\Python313\python.exe" (
    "%LOCALAPPDATA%\Programs\Python\Python313\python.exe" "%~dp0semestra_desktop.py"
    exit /b %errorlevel%
)

echo Python 3 was not found. Please install Python 3 from python.org and retry.
pause
exit /b 1
