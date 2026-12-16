@echo off
cd /d "%~dp0"

python --version >nul 2>&1
if errorlevel 1 (
  echo Python is not installed. Download it from https://www.python.org/downloads/
  echo IMPORTANT: tick "Add Python to PATH" during installation.
  pause
  exit /b
)

echo Updating yt-dlp and ffmpeg, please wait ...
python -m pip install -U -q yt-dlp imageio-ffmpeg

rem Start the app with NO black console window
start "" pythonw video_downloader_pro.py
exit
