@echo off
cd /d "%~dp0"
py -3.11 app.py 2>nul
if not errorlevel 1 goto :eof
py -3 app.py 2>nul
if not errorlevel 1 goto :eof
python app.py
if errorlevel 1 pause
