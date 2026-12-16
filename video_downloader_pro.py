#!/usr/bin/env python3
"""
Video Downloader HMAs
Developed by Eng. Hussein Ali Saadoon - HMAs Software Company
واجهة ويب احترافية (عربي / English) تعتمد على yt-dlp

التثبيت / Install:   pip install -U yt-dlp
التشغيل / Run:       python video_downloader_pro.py      (تنفتح نافذة تطبيق مستقلة / opens as an app window)
                     python video_downloader_pro.py --browser   (بالمتصفح العادي / normal browser)
ثم افتح / Then open: http://localhost:8000

للموبايل (نفس الواي فاي) / For phone on same Wi-Fi:
    python video_downloader_pro.py --share
"""
import base64
import hmac
import json
import os
import shutil
import sys
import threading
import uuid
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs, quote, unquote

try:
    import yt_dlp
except ImportError:
    sys.exit("yt-dlp is not installed / مكتبة yt-dlp مو منصبة:  pip install -U yt-dlp")

PORT = 8000
DL_DIR = os.environ.get("VD_DIR") or os.path.join(os.path.expanduser("~"), "Downloads", "Videos")
os.makedirs(DL_DIR, exist_ok=True)

JOBS = {}

# كلمة السر (اختياري): متغير VD_PASSWORD أو  --password=xxxx
PASSWORD = os.environ.get("VD_PASSWORD") or next(
    (a.split("=", 1)[1] for a in sys.argv if a.startswith("--password=")), "")


def find_ffmpeg():
    path = shutil.which("ffmpeg")
    if path:
        return path
    try:
        import imageio_ffmpeg  # pip install imageio-ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


FFMPEG = find_ffmpeg()


def find_browser():
    """يلقى Edge أو Chrome حتى يفتح البرنامج بنافذة مستقلة (بدون شريط عنوان)"""
    env = os.environ.get("VD_BROWSER")
    if env and os.path.isfile(env):
        return env
    cands = []
    for var in ("PROGRAMFILES(X86)", "PROGRAMFILES", "LOCALAPPDATA"):
        base = os.environ.get(var)
        if base:
            cands += [os.path.join(base, "Microsoft", "Edge", "Application", "msedge.exe"),
                      os.path.join(base, "Google", "Chrome", "Application", "chrome.exe")]
    for c in cands:
        if os.path.isfile(c):
            return c
    for name in ("msedge", "chrome", "google-chrome", "chromium", "chromium-browser"):
        w = shutil.which(name)
        if w:
            return w
    return None


def open_app_window(url, server):
    """يفتح نافذة تطبيق مستقلة؛ وإذا انسدت النافذة يتوقف البرنامج"""
    exe = find_browser()
    if not exe or "--browser" in sys.argv:
        webbrowser.open(url)
        return
    import subprocess
    import tempfile
    import time
    profile = os.path.join(tempfile.gettempdir(), "vd_hmas_profile")
    try:
        proc = subprocess.Popen([exe, f"--app={url}", f"--user-data-dir={profile}",
                                 "--window-size=980,860", "--no-first-run",
                                 "--no-default-browser-check"])
    except Exception:
        webbrowser.open(url)
        return
    started = time.time()

    def watch():
        proc.wait()
        if time.time() - started > 5:  # النافذة انسدت فعلاً
            server.shutdown()

    threading.Thread(target=watch, daemon=True).start()


def lan_ip():
    import socket
    try:
        sk = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sk.connect(("8.8.8.8", 80))  # لا يرسل شي، فقط يعرف ايبي الجهاز
        ip = sk.getsockname()[0]
        sk.close()
        return ip
    except Exception:
        return "YOUR-PC-IP"

PAGE = r"""<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="author" content="Eng. Hussein Ali Saadoon - HMAs Software Company">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Video Downloader HMAs</title>
<link rel="icon" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'%3E%3Crect width='64' height='64' rx='14' fill='%234f46e5'/%3E%3Ctext x='32' y='41' font-family='Arial' font-size='21' font-weight='700' text-anchor='middle' fill='white'%3EHMAs%3C/text%3E%3C/svg%3E">
<style>
  :root {
    --bg:#f4f6fb; --card:#ffffff; --text:#0f172a; --muted:#64748b; --line:#e2e8f0;
    --accent:#4f46e5; --accent2:#7c3aed; --ok:#16a34a; --bad:#dc2626; --soft:#eef2ff;
    --shadow:0 1px 2px rgba(15,23,42,.06), 0 8px 24px rgba(15,23,42,.06);
  }
  :root[data-theme="dark"] {
    --bg:#0b1020; --card:#131a2e; --text:#e6eaf5; --muted:#8b97b5; --line:#232c47;
    --accent:#6d7bff; --accent2:#a06bff; --ok:#4ade80; --bad:#f87171; --soft:#1a2240;
    --shadow:0 1px 2px rgba(0,0,0,.4), 0 8px 24px rgba(0,0,0,.35);
  }
  * { box-sizing:border-box; }
  html,body { margin:0; }
  body { background:var(--bg); color:var(--text); font-family:"Segoe UI",system-ui,Tahoma,Arial,sans-serif; line-height:1.5; }
  .hero { background:linear-gradient(135deg,var(--accent),var(--accent2)); color:#fff; padding:20px 16px 90px; }
  .bar-top { max-width:760px; margin:0 auto; display:flex; align-items:center; justify-content:space-between; gap:12px; }
  .brand { display:flex; align-items:center; gap:10px; font-weight:700; font-size:1.1rem; }
  .logo { height:36px; padding:0 12px; border-radius:11px; background:#fff; color:var(--accent); display:grid; place-items:center; font-weight:800; font-size:.95rem; letter-spacing:.4px; direction:ltr; }
  .tools { display:flex; gap:8px; }
  .pill { border:1px solid rgba(255,255,255,.35); background:rgba(255,255,255,.14); color:#fff; border-radius:99px; padding:6px 14px; font:inherit; font-size:.85rem; cursor:pointer; }
  .pill:hover { background:rgba(255,255,255,.25); }
  .langsw { display:inline-flex; border:1px solid rgba(255,255,255,.4); border-radius:99px; overflow:hidden; }
  .langsw button { border:0; background:transparent; color:#fff; padding:6px 14px; font:inherit; font-size:.85rem; cursor:pointer; }
  .langsw button.on { background:#fff; color:var(--accent); font-weight:700; }
  .hero h1 { max-width:760px; margin:28px auto 6px; font-size:1.7rem; }
  .hero p { max-width:760px; margin:0 auto; opacity:.9; }
  main { max-width:760px; margin:-62px auto 0; padding:0 16px 40px; }
  .card { background:var(--card); border:1px solid var(--line); border-radius:18px; padding:18px; box-shadow:var(--shadow); margin-bottom:16px; }
  .input-wrap { position:relative; }
  textarea { width:100%; min-height:104px; resize:vertical; border:1.5px solid var(--line); border-radius:12px; padding:12px 14px; background:var(--bg); color:var(--text); font:inherit; direction:ltr; text-align:left; outline:none; }
  textarea:focus { border-color:var(--accent); }
  .paste { position:absolute; top:8px; inset-inline-end:8px; border:1px solid var(--line); background:var(--card); color:var(--text); border-radius:8px; padding:4px 10px; font:inherit; font-size:.8rem; cursor:pointer; }
  .opts { display:flex; flex-wrap:wrap; gap:12px; align-items:center; margin-top:14px; }
  .seg { display:inline-flex; background:var(--bg); border:1px solid var(--line); border-radius:10px; padding:3px; }
  .seg button { border:0; background:transparent; color:var(--muted); font:inherit; font-size:.9rem; padding:6px 16px; border-radius:8px; cursor:pointer; }
  .seg button.on { background:var(--card); color:var(--accent); font-weight:600; box-shadow:0 1px 3px rgba(0,0,0,.12); }
  select { border:1px solid var(--line); background:var(--bg); color:var(--text); border-radius:10px; padding:8px 12px; font:inherit; }
  .spacer { flex:1; }
  .go { border:0; border-radius:12px; padding:11px 30px; font:inherit; font-weight:700; color:#fff; background:linear-gradient(135deg,var(--accent),var(--accent2)); cursor:pointer; }
  .go:disabled { opacity:.55; cursor:default; }
  .sites { display:flex; flex-wrap:wrap; gap:6px; margin-top:14px; }
  .chip { font-size:.75rem; color:var(--muted); background:var(--soft); border-radius:99px; padding:3px 10px; }
  h2 { font-size:1rem; margin:0 0 12px; }
  .job { display:flex; gap:12px; padding:12px 0; border-top:1px solid var(--line); }
  .job:first-of-type { border-top:0; padding-top:0; }
  .thumb { width:96px; height:60px; border-radius:10px; background:var(--soft); object-fit:cover; flex:none; }
  .info { flex:1; min-width:0; }
  .title { font-weight:600; font-size:.92rem; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
  .url { color:var(--muted); font-size:.75rem; direction:ltr; text-align:start; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
  .prog { height:6px; background:var(--line); border-radius:99px; margin:8px 0 5px; overflow:hidden; }
  .prog i { display:block; height:100%; width:0; background:linear-gradient(90deg,var(--accent),var(--accent2)); transition:width .3s; }
  .meta { display:flex; justify-content:space-between; gap:8px; font-size:.78rem; color:var(--muted); flex-wrap:wrap; }
  .ok { color:var(--ok); font-weight:600; } .bad { color:var(--bad); font-weight:600; }
  .btn-sm { display:inline-block; border:1px solid var(--line); background:var(--soft); color:var(--accent); border-radius:8px; padding:3px 12px; font:inherit; font-size:.8rem; text-decoration:none; cursor:pointer; }
  .file { display:flex; align-items:center; gap:10px; padding:9px 0; border-top:1px solid var(--line); }
  .file:first-of-type { border-top:0; }
  .fname { flex:1; min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; direction:ltr; text-align:start; font-size:.88rem; }
  .fsize { color:var(--muted); font-size:.78rem; }
  .del { color:var(--bad); }
  .empty { color:var(--muted); font-size:.9rem; text-align:center; padding:6px 0; }
  .credit { margin-top:14px; padding-top:14px; border-top:1px solid var(--line); direction:ltr; line-height:1.7; }
  .credit b { color:var(--text); }
  .credit .hm { color:var(--accent); font-weight:800; letter-spacing:.4px; }
  footer { text-align:center; color:var(--muted); font-size:.78rem; padding:0 16px 28px; max-width:760px; margin:0 auto; }
  @media (max-width:520px) { .thumb { width:72px; height:46px; } .hero h1 { font-size:1.35rem; } .go { width:100%; } }
</style>
</head>
<body>
<div class="hero">
  <div class="bar-top">
    <div class="brand">
      <span class="logo">HMAs</span>
      <span data-i18n="brand"></span>
    </div>
    <div class="tools">
      <button class="pill" id="theme">🌓</button>
      <div class="langsw" id="langsw"><button data-lang="ar">العربية</button><button data-lang="en">English</button></div>
    </div>
  </div>
  <h1 data-i18n="headline"></h1>
  <p data-i18n="subline"></p>
</div>

<main>
  <section class="card" id="offline" hidden style="border-color:var(--bad)">
    <strong data-i18n="offline_t"></strong>
    <div style="color:var(--muted);margin-top:4px" data-i18n="offline"></div>
  </section>
  <section class="card">
    <div class="input-wrap">
      <textarea id="urls" spellcheck="false" data-i18n-ph="placeholder"></textarea>
      <button class="paste" id="paste" data-i18n="paste"></button>
    </div>
    <div class="opts">
      <div class="seg" id="mode">
        <button data-mode="video" class="on" data-i18n="video"></button>
        <button data-mode="audio" data-i18n="audio"></button>
      </div>
      <select id="quality">
        <option value="0" data-i18n="q_best"></option>
        <option value="1080">1080p</option>
        <option value="720">720p</option>
        <option value="480">480p</option>
        <option value="360">360p</option>
      </select>
      <span class="spacer"></span>
      <button class="go" id="go" data-i18n="download"></button>
    </div>
    <div class="sites">
      <span class="chip">YouTube</span><span class="chip">TikTok</span><span class="chip">Instagram</span>
      <span class="chip">Facebook</span><span class="chip">X / Twitter</span><span class="chip">Reddit</span>
      <span class="chip">Vimeo</span><span class="chip">Snapchat</span><span class="chip">+1000</span>
    </div>
  </section>

  <section class="card" id="jobcard" hidden>
    <h2 data-i18n="current"></h2>
    <div id="jobs"></div>
  </section>

  <section class="card">
    <h2 data-i18n="library"></h2>
    <div id="files"></div>
  </section>
</main>

<footer>
  <div data-i18n="note"></div>
  <div class="credit">
    <div>Developed by <b>Eng. Hussein Ali Saadoon</b></div>
    <div><span class="hm">HMAs</span> Software Company</div>
  </div>
  <div style="margin-top:8px;opacity:.6">HMAs v2.8</div>
</footer>

<script>
const T = {
  ar: {
    brand:"Video Downloader HMAs", headline:"حمّل أي فيديو بضغطة وحدة",
    subline:"الصق الرابط من يوتيوب، تيك توك، انستغرام وغيرها واختر الجودة.",
    placeholder:"https://...   (رابط بكل سطر)", paste:"لصق", video:"فيديو", audio:"صوت MP3",
    q_best:"أعلى جودة", download:"تحميل", current:"التحميلات الحالية", library:"الملفات المحمّلة",
    empty:"ما كو ملفات بعد", save:"حفظ", del:"حذف", confirm_del:"تحذف هذا الملف؟",
    waiting:"بالانتظار", downloading:"جاري التحميل", processing:"جاري المعالجة...", done:"✅ تم", error:"❌ فشل",
    offline_t:"⚠ الصفحة مفتوحة بدون البرنامج", offline:"شغّل start.bat أولاً، وبعدها افتح http://localhost:8000 (الصفحة لحالها ما تقدر تحمّل).", need_url:"الصق رابط فيديو أولاً", bad_url:"أحد الروابط غير صحيح",
    note:"للاستخدام الشخصي فقط. احترم حقوق أصحاب المحتوى.", eta:"المتبقي", other:"EN"
  },
  en: {
    brand:"Video Downloader HMAs", headline:"Download any video in one click",
    subline:"Paste a link from YouTube, TikTok, Instagram and more, then pick a quality.",
    placeholder:"https://...   (one link per line)", paste:"Paste", video:"Video", audio:"Audio MP3",
    q_best:"Best quality", download:"Download", current:"Current downloads", library:"Downloaded files",
    empty:"No files yet", save:"Save", del:"Delete", confirm_del:"Delete this file?",
    waiting:"Waiting", downloading:"Downloading", processing:"Processing...", done:"✅ Done", error:"❌ Failed",
    offline_t:"⚠ Page opened without the program", offline:"Run start.bat first, then open http://localhost:8000 (the page alone cannot download).", need_url:"Paste a video link first", bad_url:"One of the links is not valid",
    note:"For personal use only. Respect content creators' rights.", eta:"ETA", other:"عربي"
  }
};
const $ = id => document.getElementById(id);
const store = { get(k){ try { return localStorage.getItem(k); } catch(e){ return null; } },
                set(k,v){ try { localStorage.setItem(k,v); } catch(e){} } };

const qLang = new URLSearchParams(location.search).get('lang');
let lang = (qLang === 'en' || qLang === 'ar') ? qLang : (store.get('lang') || ((navigator.language || '').toLowerCase().startsWith('ar') ? 'ar' : 'en'));
let mode = 'video', lastJob = null, lastFiles = [], timer = null;
const t = k => T[lang][k];

function applyLang() {
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
  document.title = t('brand');
  document.querySelectorAll('[data-i18n]').forEach(el => el.textContent = t(el.dataset.i18n));
  document.querySelectorAll('[data-i18n-ph]').forEach(el => el.placeholder = t(el.dataset.i18nPh));
  document.querySelectorAll('#langsw button').forEach(b => b.classList.toggle('on', b.dataset.lang === lang));
  renderJobs(); renderFiles();
}

function applyTheme(th) {
  document.documentElement.dataset.theme = th;
  store.set('theme', th);
}
applyTheme(store.get('theme') || (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'));

const fmtBytes = n => {
  if (!n) return '';
  const u = ['B','KB','MB','GB']; let i = 0;
  while (n >= 1024 && i < 3) { n /= 1024; i++; }
  return n.toFixed(i ? 1 : 0) + ' ' + u[i];
};
const fmtTime = s => {
  if (s == null) return '';
  s = Math.round(s); return Math.floor(s/60) + ':' + String(s%60).padStart(2,'0');
};

function renderJobs() {
  if (!lastJob) return;
  $('jobcard').hidden = false;
  const box = $('jobs'); box.innerHTML = '';
  lastJob.items.forEach(it => {
    const row = document.createElement('div'); row.className = 'job';
    const img = document.createElement('img'); img.className = 'thumb'; img.alt = '';
    img.referrerPolicy = 'no-referrer'; if (it.thumb) img.src = it.thumb;
    img.onerror = () => { img.removeAttribute('src'); };
    const info = document.createElement('div'); info.className = 'info';
    const title = document.createElement('div'); title.className = 'title'; title.textContent = it.title || it.url;
    const url = document.createElement('div'); url.className = 'url'; url.textContent = it.url;
    const prog = document.createElement('div'); prog.className = 'prog';
    const fill = document.createElement('i'); fill.style.width = it.pct + '%'; prog.appendChild(fill);
    const meta = document.createElement('div'); meta.className = 'meta';
    const st = document.createElement('span');
    if (it.status === 'downloading') {
      st.textContent = t('downloading') + ' ' + Math.round(it.pct) + '%';
    } else {
      st.textContent = t(it.status);
      if (it.status === 'done') st.className = 'ok';
      if (it.status === 'error') { st.className = 'bad'; st.textContent += ': ' + it.error; }
    }
    const right = document.createElement('span');
    if (it.status === 'downloading') {
      right.textContent = [fmtBytes(it.speed) && fmtBytes(it.speed) + '/s', it.eta != null ? t('eta') + ' ' + fmtTime(it.eta) : ''].filter(Boolean).join('  •  ');
    }
    if (it.file) {
      const a = document.createElement('a'); a.className = 'btn-sm'; a.textContent = t('save');
      a.href = '/files/' + encodeURIComponent(it.file); right.appendChild(a);
    }
    meta.append(st, right);
    info.append(title, url, prog, meta);
    row.append(img, info); box.appendChild(row);
  });
}

function renderFiles() {
  const box = $('files'); box.innerHTML = '';
  if (!lastFiles.length) { const e = document.createElement('div'); e.className = 'empty'; e.textContent = t('empty'); box.appendChild(e); return; }
  lastFiles.forEach(f => {
    const row = document.createElement('div'); row.className = 'file';
    const n = document.createElement('div'); n.className = 'fname'; n.textContent = f.name; n.title = f.name;
    const s = document.createElement('span'); s.className = 'fsize'; s.textContent = fmtBytes(f.size);
    const a = document.createElement('a'); a.className = 'btn-sm'; a.textContent = t('save'); a.href = '/files/' + encodeURIComponent(f.name);
    const d = document.createElement('button'); d.className = 'btn-sm del'; d.textContent = t('del');
    d.onclick = async () => {
      if (!confirm(t('confirm_del'))) return;
      await fetch('/api/delete', { method:'POST', headers:{'Content-Type':'application/json'}, body: JSON.stringify({ name: f.name }) });
      loadFiles();
    };
    row.append(n, s, a, d); box.appendChild(row);
  });
}

async function loadFiles() {
  try { lastFiles = await (await fetch('/api/files')).json(); } catch(e) { lastFiles = []; }
  renderFiles();
}

async function poll(id) {
  try {
    lastJob = await (await fetch('/api/status?id=' + id)).json();
    renderJobs();
    if (lastJob.finished) { clearInterval(timer); $('go').disabled = false; loadFiles(); }
  } catch(e) {}
}

$('langsw').onclick = e => { const b = e.target.closest('button'); if (!b) return; lang = b.dataset.lang; store.set('lang', lang); applyLang(); };
$('theme').onclick = () => applyTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark');
$('paste').onclick = async () => {
  try { const txt = await navigator.clipboard.readText(); if (txt) $('urls').value = ($('urls').value.trim() ? $('urls').value.trim() + '\n' : '') + txt.trim(); }
  catch(e) { $('urls').focus(); }
};
$('mode').onclick = e => {
  const b = e.target.closest('button'); if (!b) return;
  mode = b.dataset.mode;
  document.querySelectorAll('#mode button').forEach(x => x.classList.toggle('on', x === b));
  $('quality').style.display = mode === 'audio' ? 'none' : '';
};
$('urls').addEventListener('keydown', e => { if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) $('go').click(); });

$('go').onclick = async () => {
  const urls = $('urls').value.split('\n').map(s => s.trim()).filter(Boolean);
  if (!urls.length) return alert(t('need_url'));
  if (urls.some(u => !/^https?:\/\//i.test(u))) return alert(t('bad_url'));
  $('go').disabled = true;
  const r = await fetch('/api/download', { method:'POST', headers:{'Content-Type':'application/json'},
    body: JSON.stringify({ urls, audio: mode === 'audio', quality: parseInt($('quality').value, 10) }) });
  const { id } = await r.json();
  clearInterval(timer); timer = setInterval(() => poll(id), 700); poll(id);
};

if (location.protocol === 'file:') $('offline').hidden = false;
applyLang(); loadFiles();
</script>
</body>
</html>
"""


def run_job(job_id, audio, quality):
    job = JOBS[job_id]
    for item in job["items"]:
        def hook(d, item=item):
            info = d.get("info_dict") or {}
            item["title"] = info.get("title") or item["title"]
            item["thumb"] = info.get("thumbnail") or item["thumb"]
            if d["status"] == "downloading":
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                item["status"] = "downloading"
                item["speed"] = d.get("speed") or 0
                item["eta"] = d.get("eta")
                if total:
                    item["pct"] = d.get("downloaded_bytes", 0) * 100 / total
            elif d["status"] == "finished":
                item["status"] = "processing"
                item["pct"] = 100

        def post_hook(path, item=item):
            item["file"] = os.path.basename(path)

        opts = {
            "outtmpl": os.path.join(DL_DIR, "%(extractor)s_%(title).80s_%(id)s.%(ext)s"),
            "noplaylist": True,
            "windowsfilenames": True,
            "retries": 5,
            "quiet": True,
            "no_warnings": True,
            "merge_output_format": "mp4",
            "progress_hooks": [hook],
            "post_hooks": [post_hook],
            # تيك توك: يطلب النسخة بدون علامة مائية إذا متوفرة
            "extractor_args": {"tiktok": {"api_hostname": "api22-normal-c-alisg.tiktokv.com"}},
        }
        q = f"[height<={quality}]" if quality else ""
        if FFMPEG:
            opts["ffmpeg_location"] = FFMPEG
            if audio:
                opts["format"] = "bestaudio/best"
                opts["postprocessors"] = [{"key": "FFmpegExtractAudio", "preferredcodec": "mp3", "preferredquality": "192"}]
            else:
                opts["format"] = f"bestvideo*{q}+bestaudio/best{q}/best"
        else:
            # بدون ffmpeg: نحمّل ملف جاهز (صوت+صورة) بدون دمج / no merging possible
            if audio:
                opts["format"] = "bestaudio[ext=m4a]/bestaudio/best"
            else:
                opts["format"] = f"best[ext=mp4]{q}/best{q}/best"

        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                ydl.download([item["url"]])
            item["status"] = "done"
        except Exception as e:
            item["status"] = "error"
            item["error"] = str(e).replace("ERROR: ", "")[:200]
            print("ERROR:", e)
    job["finished"] = True


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def send_json(self, obj, code=200):
        data = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def check_auth(self):
        if not PASSWORD:
            return True
        h = self.headers.get("Authorization", "")
        if h.startswith("Basic "):
            try:
                up = base64.b64decode(h[6:]).decode("utf-8")
                pw = up.split(":", 1)[1] if ":" in up else ""
                if hmac.compare_digest(pw.encode(), PASSWORD.encode()):
                    return True
            except Exception:
                pass
        self.send_response(401)
        self.send_header("WWW-Authenticate", 'Basic realm="Video Downloader HMAs"')
        self.send_header("Content-Length", "0")
        self.end_headers()
        return False

    def read_body(self):
        try:
            return json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
        except Exception:
            return {}

    def do_GET(self):
        if not self.check_auth():
            return
        u = urlparse(self.path)
        if u.path == "/":
            page = PAGE
            try:
                with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "index.html"), encoding="utf-8") as f:
                    page = f.read()
            except OSError:
                pass
            data = page.encode()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        elif u.path == "/api/status":
            jid = parse_qs(u.query).get("id", [""])[0]
            self.send_json(JOBS.get(jid, {"items": [], "finished": True}))
        elif u.path == "/api/files":
            files = [f for f in os.listdir(DL_DIR) if os.path.isfile(os.path.join(DL_DIR, f))]
            files.sort(key=lambda f: os.path.getmtime(os.path.join(DL_DIR, f)), reverse=True)
            self.send_json([{"name": f, "size": os.path.getsize(os.path.join(DL_DIR, f))} for f in files[:50]])
        elif u.path.startswith("/files/"):
            name = os.path.basename(unquote(u.path[len("/files/"):]))
            path = os.path.join(DL_DIR, name)
            if not os.path.isfile(path):
                self.send_error(404)
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(os.path.getsize(path)))
            self.send_header("Content-Disposition", "attachment; filename*=UTF-8''" + quote(name))
            self.end_headers()
            with open(path, "rb") as f:
                shutil.copyfileobj(f, self.wfile)
        else:
            self.send_error(404)

    def do_POST(self):
        if not self.check_auth():
            return
        body = self.read_body()
        if self.path == "/api/download":
            urls = [x for x in body.get("urls", []) if isinstance(x, str) and x.lower().startswith(("http://", "https://"))]
            if not urls:
                self.send_json({"error": "no urls"}, 400)
                return
            try:
                quality = int(body.get("quality") or 0)
            except (TypeError, ValueError):
                quality = 0
            jid = uuid.uuid4().hex[:10]
            JOBS[jid] = {
                "finished": False,
                "items": [{"url": x, "title": "", "thumb": "", "status": "waiting", "pct": 0,
                           "speed": 0, "eta": None, "file": None, "error": ""} for x in urls],
            }
            threading.Thread(target=run_job, args=(jid, bool(body.get("audio")), quality), daemon=True).start()
            self.send_json({"id": jid})
        elif self.path == "/api/delete":
            name = os.path.basename(str(body.get("name", "")))
            path = os.path.join(DL_DIR, name)
            if name and os.path.isfile(path):
                os.remove(path)
            self.send_json({"ok": True})
        else:
            self.send_error(404)


if __name__ == "__main__":
    host = "0.0.0.0" if "--share" in sys.argv else "127.0.0.1"
    server = None
    port = PORT
    last = PORT if "--strict-port" in sys.argv else PORT + 10
    for port in range(PORT, last + 1):
        try:
            server = ThreadingHTTPServer((host, port), Handler)
            break
        except OSError:
            print(f"Port {port} is busy (an old copy may be running) / المنفذ {port} مشغول، أجرب اللي بعده...")
    if server is None:
        sys.exit("No free port found. Close old CMD windows / ما لقيت منفذ فاضي، سكّر نوافذ CMD القديمة")
    print("=== Video Downloader HMAs v2.8 ===")
    print("Developed by Eng. Hussein Ali Saadoon  |  HMAs Software Company")
    print(f"Running / شغال:  http://localhost:{port}")
    print(f"Saved to / الحفظ في: {DL_DIR}")
    if host == "0.0.0.0":
        print(f"Phone / الموبايل (نفس الواي فاي):  http://{lan_ip()}:{port}")
    print("Password protection:", "ON" if PASSWORD else "OFF")
    print("ffmpeg:", FFMPEG or "NOT FOUND (pip install imageio-ffmpeg)")
    print("Stop: Ctrl+C")
    if host == "127.0.0.1" and "--no-browser" not in sys.argv:
        threading.Timer(1.0, lambda: open_app_window(f"http://localhost:{port}", server)).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped / تم الإيقاف")
