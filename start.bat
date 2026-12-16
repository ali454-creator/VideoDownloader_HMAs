@echo off
title Video Downloader HMAs
cd /d "%~dp0"

python --version >nul 2>&1
if errorlevel 1 (
  echo Python is not installed. Download it from https://www.python.org/downloads/
  echo IMPORTANT: tick "Add Python to PATH" during installation.
  pause
  exit /b
)

echo Installing / updating yt-dlp and ffmpeg ...
python -m pip install -U yt-dlp imageio-ffmpeg

echo.
echo Starting Video Downloader HMAs ...
python video_downloader_pro.py
pause
