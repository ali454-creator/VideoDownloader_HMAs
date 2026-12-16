#!/data/data/com.termux/files/usr/bin/bash
# Video Downloader HMAs - Android (Termux) setup
set -e
SRC="$(cd "$(dirname "$0")" && pwd)"
APP="$HOME/vd-app"

echo "== Installing Python and ffmpeg =="
pkg update -y
pkg install -y python ffmpeg

echo "== Installing yt-dlp =="
pip install -U yt-dlp

echo "== Copying the app =="
mkdir -p "$APP"
cp "$SRC/video_downloader_pro.py" "$SRC/index.html" "$APP/"
mkdir -p "$HOME/storage/downloads/VideoDownloader"

cat > "$HOME/vd" <<LAUNCH
#!/data/data/com.termux/files/usr/bin/bash
cd "$APP"
pip install -U yt-dlp >/dev/null 2>&1 || true
VD_DIR="\$HOME/storage/downloads/VideoDownloader" python video_downloader_pro.py --no-browser
LAUNCH
chmod +x "$HOME/vd"

echo
echo "Done!  To start the app run:   ~/vd"
echo "Then open Chrome and go to:    http://localhost:8000"
echo "Videos are saved in your phone's Download/VideoDownloader folder."
