@echo off
title Video Downloader HMAs (Phone mode)
cd /d "%~dp0"

python --version >nul 2>&1
if errorlevel 1 (
  echo Python is not installed. Download it from https://www.python.org/downloads/
  pause
  exit /b
)

python -m pip install -U yt-dlp imageio-ffmpeg

echo.
echo ============================================================
echo  On your phone (same Wi-Fi) open the "Phone" link printed below.
echo  If Windows Firewall asks, click "Allow access".
echo ============================================================
echo.
python video_downloader_pro.py --share
pause
