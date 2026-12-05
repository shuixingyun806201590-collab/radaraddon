@echo off
setlocal
where py >nul 2>nul
if errorlevel 1 (
    python -X utf8 "%~dp0run_dh.py" %*
) else (
    py -3 -X utf8 "%~dp0run_dh.py" %*
)
set "status=%errorlevel%"
if "%~1"=="" pause
exit /b %status%
