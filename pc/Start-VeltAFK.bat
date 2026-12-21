@echo off
title VeltLauncher PC Client
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 (
  echo [VeltLauncher] Node.js is required. Download LTS from https://nodejs.org/
  pause
  exit /b 1
)

if not exist "node_modules" (
  echo [VeltLauncher] First-time setup: installing dependencies...
  call npm install
)

echo [VeltLauncher] Starting local engine on http://localhost:3000 ...
start "" http://localhost:3000
node src/server.js
pause
