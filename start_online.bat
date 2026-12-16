@echo off
title Video Downloader HMAs (Online link)
cd /d "%~dp0"

python --version >nul 2>&1
if errorlevel 1 (
  echo Python is not installed. Download it from https://www.python.org/downloads/
  pause
  exit /b
)

echo Installing / updating yt-dlp and ffmpeg ...
python -m pip install -U yt-dlp imageio-ffmpeg

if not exist cloudflared.exe (
  echo.
  echo Downloading cloudflared ...
  powershell -NoProfile -Command "Invoke-WebRequest -Uri https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe -OutFile cloudflared.exe"
)
if not exist cloudflared.exe (
  echo Could not download cloudflared. Check your internet connection.
  pause
  exit /b
)

echo.
echo Choose a password for your online link (letters and numbers only).
set /p "VD_PASSWORD=Password: "
if "%VD_PASSWORD%"=="" (
  echo A password is required for online access.
  pause
  exit /b
)

start "Video Downloader Server - keep open" cmd /k python video_downloader_pro.py --no-browser --strict-port
timeout /t 4 >nul

echo.
echo ============================================================
echo  Look for a link like  https://something.trycloudflare.com
echo  Open it from your phone. When asked to sign in:
echo     User name: anything      Password: the one you chose
echo  Keep BOTH windows open. Close them to stop sharing.
echo ============================================================
echo.
cloudflared.exe tunnel --url http://localhost:8000
pause
