@echo off
cd /d "%~dp0"
call run.bat gui
if errorlevel 1 pause
