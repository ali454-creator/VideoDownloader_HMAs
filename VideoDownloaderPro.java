/*
 * Video Downloader HMAs  (Java edition)
 * Developed by Eng. Hussein Ali Saadoon - HMAs Software Company
 * واجهة ويب احترافية (عربي / English) تعتمد على yt-dlp
 *
 * المتطلبات / Requirements:  Java 17+  ,  yt-dlp  (yt-dlp.exe بجانب البرنامج أو في PATH أو pip install -U yt-dlp)
 *                            ffmpeg (اختياري / optional)
 * التشغيل / Run:   java -jar VideoDownloaderPro.jar        (أو / or:  java VideoDownloaderPro.java)
 *                  --browser   --share   --no-browser   --strict-port   --password=xxxx
 */
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

public class VideoDownloaderPro {

    static final int PORT = 8000;
    static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().startsWith("windows");
    static final Path DL_DIR = Paths.get(System.getenv("VD_DIR") != null && !System.getenv("VD_DIR").isEmpty()
            ? System.getenv("VD_DIR")
            : Paths.get(System.getProperty("user.home"), "Downloads", "Videos").toString());
    static final Map<String, Job> JOBS = new ConcurrentHashMap<>();
    static final Set<Process> RUNNING = ConcurrentHashMap.newKeySet();

    static List<String> ARGS;
    static String PASSWORD = "";
    static List<String> YTDLP;
    static String FFMPEG;

    static class Item {
        final String url;
        volatile String title = "", thumb = "", status = "waiting", file, error = "";
        volatile double pct, speed;
        volatile Long eta;

        Item(String url) { this.url = url; }

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("url", url);
            m.put("title", title);
            m.put("thumb", thumb);
            m.put("status", status);
            m.put("pct", pct);
            m.put("speed", speed);
            m.put("eta", eta);
            m.put("file", file);
            m.put("error", error);
            return m;
        }
    }

    static class Job {
        final List<Item> items = new ArrayList<>();
        volatile boolean finished;
    }

    // ---------------------------------------------------------------- tools
    static String which(String name) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            for (String n : WINDOWS ? new String[]{name + ".exe"} : new String[]{name}) {
                File f = new File(dir, n);
                if (f.isFile() && f.canExecute()) return f.getAbsolutePath();
            }
        }
        return null;
    }

    static Path appDir() {
        try {
            Path p = Paths.get(VideoDownloaderPro.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (Exception e) {
            return Paths.get("").toAbsolutePath();
        }
    }

    /** يشغّل أمر ويرجع أول سطر من المخرجات إذا نجح */
    static String firstLine(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line = r.readLine();
                while (r.readLine() != null) { /* drain */ }
                return p.waitFor() == 0 ? line : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    static List<String> findYtDlp() {
        String env = System.getenv("VD_YTDLP");
        if (env != null && new File(env).isFile()) return List.of(env);
        String exe = WINDOWS ? "yt-dlp.exe" : "yt-dlp";
        for (Path dir : new Path[]{appDir(), Paths.get("").toAbsolutePath()}) {
            if (Files.isRegularFile(dir.resolve(exe))) return List.of(dir.resolve(exe).toString());
        }
        String w = which("yt-dlp");
        if (w != null) return List.of(w);
        for (String py : new String[]{"python", "python3", "py"}) {
            if (firstLine(py, "-m", "yt_dlp", "--version") != null) return List.of(py, "-m", "yt_dlp");
        }
        return null;
    }

    static String findFfmpeg() {
        String path = which("ffmpeg");
        if (path != null) return path;
        for (String py : new String[]{"python", "python3", "py"}) {
            String p = firstLine(py, "-c", "import imageio_ffmpeg;print(imageio_ffmpeg.get_ffmpeg_exe())");
            if (p != null) return p;
        }
        return null;
    }

    /** يلقى Edge أو Chrome حتى يفتح البرنامج بنافذة مستقلة (بدون شريط عنوان) */
    static String findBrowser() {
        String env = System.getenv("VD_BROWSER");
        if (env != null && new File(env).isFile()) return env;
        for (String var : new String[]{"PROGRAMFILES(X86)", "PROGRAMFILES", "LOCALAPPDATA"}) {
            String base = System.getenv(var);
            if (base == null) continue;
            for (Path p : new Path[]{Paths.get(base, "Microsoft", "Edge", "Application", "msedge.exe"),
                    Paths.get(base, "Google", "Chrome", "Application", "chrome.exe")}) {
                if (Files.isRegularFile(p)) return p.toString();
            }
        }
        for (String name : new String[]{"msedge", "chrome", "google-chrome", "chromium", "chromium-browser"}) {
            String w = which(name);
            if (w != null) return w;
        }
        return null;
    }

    static void openDefaultBrowser(String url) {
        try {
            Desktop.getDesktop().browse(new URI(url));
        } catch (Throwable e) {
            System.out.println("Open / افتح: " + url);
        }
    }

    /** يفتح نافذة تطبيق مستقلة؛ وإذا انسدت النافذة يتوقف البرنامج */
    static void openAppWindow(String url) {
        String exe = findBrowser();
        if (exe == null || ARGS.contains("--browser")) {
            openDefaultBrowser(url);
            return;
        }
        String profile = Paths.get(System.getProperty("java.io.tmpdir"), "vd_hmas_profile").toString();
        try {
            Process proc = new ProcessBuilder(exe, "--app=" + url, "--user-data-dir=" + profile,
                    "--window-size=980,860", "--no-first-run", "--no-default-browser-check")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            long started = System.currentTimeMillis();
            proc.onExit().thenRun(() -> {
                if (System.currentTimeMillis() - started > 5000) System.exit(0); // النافذة انسدت فعلاً
            });
        } catch (IOException e) {
            openDefaultBrowser(url);
        }
    }

    static String lanIp() {
        try (DatagramSocket s = new DatagramSocket()) {
            s.connect(InetAddress.getByName("8.8.8.8"), 80); // لا يرسل شي، فقط يعرف ايبي الجهاز
            return s.getLocalAddress().getHostAddress();
        } catch (Exception e) {
            return "YOUR-PC-IP";
        }
    }

    // ---------------------------------------------------------------- download
    static double num(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0; // "NA"
        }
    }

    static List<String> buildCommand(String url, boolean audio, int quality) {
        List<String> c = new ArrayList<>(YTDLP);
        Collections.addAll(c,
                "--ignore-config", "--encoding", "utf-8",
                "-o", DL_DIR.toAbsolutePath().toString().replace("%", "%%")
                        + File.separator + "%(extractor)s_%(title).80s_%(id)s" + (audio ? "_audio" : "") + ".%(ext)s",
                "--no-playlist", "--windows-filenames", "--retries", "5", "--no-warnings",
                "--merge-output-format", "mp4",
                // تيك توك: يطلب النسخة بدون علامة مائية إذا متوفرة
                "--extractor-args", "tiktok:api_hostname=api22-normal-c-alisg.tiktokv.com",
                "--no-simulate", "--progress", "--newline",
                "--progress-template", "download:VDP|%(progress.status)s|%(progress.downloaded_bytes)s|"
                        + "%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s",
                "--print", "before_dl:VDT|%(title)s",
                "--print", "before_dl:VDI|%(thumbnail|)s",
                "--print", "after_move:VDF|%(filepath)s");

        String q = quality > 0 ? "[height<=" + quality + "]" : "";
        if (FFMPEG != null) {
            Collections.addAll(c, "--ffmpeg-location", FFMPEG);
            if (audio) {
                Collections.addAll(c, "-f", "bestaudio/best", "-x", "--audio-format", "mp3", "--audio-quality", "192K");
            } else {
                Collections.addAll(c, "-f", "bestvideo*" + q + "+bestaudio/best" + q + "/best");
            }
        } else {
            // بدون ffmpeg: نحمّل ملف جاهز (صوت+صورة) بدون دمج / no merging possible
            Collections.addAll(c, "-f", audio ? "bestaudio[ext=m4a]/bestaudio/best"
                    : "best[ext=mp4]" + q + "/best" + q + "/best");
        }
        Collections.addAll(c, "--", url);
        return c;
    }

    static void handleLine(Item item, String line) {
        if (line.startsWith("VDP|")) {
            String[] f = line.split("\\|", -1);
            if (f.length < 7) return;
            if (f[1].equals("downloading")) {
                double total = num(f[3]) > 0 ? num(f[3]) : num(f[4]);
                item.status = "downloading";
                item.speed = num(f[5]);
                item.eta = f[6].equals("NA") ? null : (long) num(f[6]);
                if (total > 0) item.pct = Math.min(100, num(f[2]) * 100 / total);
            } else if (f[1].equals("finished")) {
                item.status = "processing";
                item.pct = 100;
            }
        } else if (line.startsWith("VDT|")) {
            item.title = line.substring(4);
        } else if (line.startsWith("VDI|")) {
            item.thumb = line.substring(4);
        } else if (line.startsWith("VDF|")) {
            item.file = Paths.get(line.substring(4)).getFileName().toString();
        }
    }

    static void fail(Item item, String message) {
        item.status = "error";
        item.error = message.length() > 200 ? message.substring(0, 200) : message;
        System.out.println("ERROR: " + message);
    }

    static void runJob(Job job, boolean audio, int quality) {
        for (Item item : job.items) {
            Process p = null;
            try {
                ProcessBuilder pb = new ProcessBuilder(buildCommand(item.url, audio, quality)).redirectErrorStream(true);
                pb.environment().put("PYTHONIOENCODING", "utf-8");
                p = pb.start();
                RUNNING.add(p);
                String error = null, last = "";
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.startsWith("ERROR:")) error = line.substring(6).trim();
                        else if (!line.isBlank()) last = line;
                        handleLine(item, line);
                    }
                }
                int code = p.waitFor();
                if (code == 0) item.status = "done";
                else fail(item, error != null ? error : last);
            } catch (Exception e) {
                fail(item, String.valueOf(e.getMessage()));
            } finally {
                if (p != null) RUNNING.remove(p);
            }
        }
        job.finished = true;
    }

    // ---------------------------------------------------------------- JSON
    static String toJson(Object o) {
        if (o == null) return "null";
        if (o instanceof Boolean || o instanceof Number) return o.toString();
        StringBuilder b = new StringBuilder();
        if (o instanceof Map<?, ?> m) {
            b.append('{');
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (b.length() > 1) b.append(',');
                b.append(toJson(e.getKey().toString())).append(':').append(toJson(e.getValue()));
            }
            return b.append('}').toString();
        }
        if (o instanceof List<?> l) {
            b.append('[');
            for (Object x : l) {
                if (b.length() > 1) b.append(',');
                b.append(toJson(x));
            }
            return b.append(']').toString();
        }
        b.append('"');
        for (char ch : o.toString().toCharArray()) {
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }

    /** قارئ JSON صغير (يكفي لطلبات الواجهة) */
    static class Json {
        private final String s;
        private int i, depth;

        Json(String s) { this.s = s; }

        private char peek() {
            while (Character.isWhitespace(s.charAt(i))) i++;
            return s.charAt(i);
        }

        Object value() {
            char c = peek();
            if (c == '"') return string();
            if (c == '{' || c == '[') {
                if (++depth > 20) throw new IllegalArgumentException("too deep");
                i++;
                Map<String, Object> map = new LinkedHashMap<>();
                List<Object> list = new ArrayList<>();
                char end = c == '{' ? '}' : ']';
                while (peek() != end) {
                    if (c == '{') {
                        String key = string();
                        if (peek() != ':') throw new IllegalArgumentException("bad json");
                        i++;
                        map.put(key, value());
                    } else {
                        list.add(value());
                    }
                    if (peek() == ',') i++;
                    else if (peek() != end) throw new IllegalArgumentException("bad json");
                }
                i++;
                depth--;
                return c == '{' ? map : list;
            }
            int start = i;
            while (i < s.length() && ",}] \t\r\n".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(start, i);
            if (t.equals("true")) return true;
            if (t.equals("false")) return false;
            if (t.equals("null")) return null;
            return Double.parseDouble(t);
        }

        private String string() {
            if (peek() != '"') throw new IllegalArgumentException("bad json");
            i++;
            StringBuilder b = new StringBuilder();
            char c;
            while ((c = s.charAt(i++)) != '"') {
                if (c != '\\') { b.append(c); continue; }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    default -> b.append(e);
                }
            }
            return b.toString();
        }
    }

    // ---------------------------------------------------------------- HTTP
    static void send(HttpExchange x, int code, String type, byte[] data) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(code, data.length == 0 ? -1 : data.length);
        if (data.length > 0) x.getResponseBody().write(data);
    }

    static void sendJson(HttpExchange x, int code, Object o) throws IOException {
        send(x, code, "application/json; charset=utf-8", toJson(o).getBytes(StandardCharsets.UTF_8));
    }

    static boolean checkAuth(HttpExchange x) throws IOException {
        if (PASSWORD.isEmpty()) return true;
        String h = x.getRequestHeaders().getFirst("Authorization");
        if (h != null && h.startsWith("Basic ")) {
            try {
                String up = new String(Base64.getDecoder().decode(h.substring(6).trim()), StandardCharsets.UTF_8);
                String pw = up.contains(":") ? up.substring(up.indexOf(':') + 1) : "";
                if (MessageDigest.isEqual(pw.getBytes(StandardCharsets.UTF_8), PASSWORD.getBytes(StandardCharsets.UTF_8)))
                    return true;
            } catch (IllegalArgumentException ignored) {
            }
        }
        x.getResponseHeaders().set("WWW-Authenticate", "Basic realm=\"Video Downloader HMAs\"");
        x.sendResponseHeaders(401, -1);
        return false;
    }

    /** اسم ملف فقط داخل مجلد التحميل (يمنع الخروج من المجلد) */
    static Path safeFile(String name) {
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return null;
        try {
            Path p = DL_DIR.resolve(name);
            return Files.isRegularFile(p) ? p : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    static List<Object> listFiles() throws IOException {
        List<File> files = new ArrayList<>();
        File[] all = DL_DIR.toFile().listFiles(File::isFile);
        if (all != null) Collections.addAll(files, all);
        Map<File, Long> time = new HashMap<>();
        files.forEach(f -> time.put(f, f.lastModified()));
        files.sort((a, b) -> Long.compare(time.get(b), time.get(a)));
        List<Object> out = new ArrayList<>();
        for (File f : files.subList(0, Math.min(50, files.size()))) {
            out.add(Map.of("name", f.getName(), "size", f.length()));
        }
        return out;
    }

    static void doGet(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getRawPath();
        if (path.equals("/")) {
            String page = PAGE;
            Path custom = appDir().resolve("index.html");
            if (Files.isRegularFile(custom)) page = Files.readString(custom);
            send(x, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/status")) {
            String query = x.getRequestURI().getQuery();
            Job job = query != null && query.startsWith("id=") ? JOBS.get(query.substring(3)) : null;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("finished", job == null || job.finished);
            List<Object> items = new ArrayList<>();
            if (job != null) job.items.forEach(it -> items.add(it.toMap()));
            out.put("items", items);
            sendJson(x, 200, out);
        } else if (path.equals("/api/files")) {
            sendJson(x, 200, listFiles());
        } else if (path.startsWith("/files/")) {
            Path file = null;
            try {
                file = safeFile(URLDecoder.decode(path.substring(7).replace("+", "%2B"), StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {
            }
            if (file == null) {
                x.sendResponseHeaders(404, -1);
                return;
            }
            String encoded = URLEncoder.encode(file.getFileName().toString(), StandardCharsets.UTF_8).replace("+", "%20");
            x.getResponseHeaders().set("Content-Type", "application/octet-stream");
            x.getResponseHeaders().set("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            long size = Files.size(file);
            x.sendResponseHeaders(200, size == 0 ? -1 : size);
            if (size > 0) Files.copy(file, x.getResponseBody());
        } else {
            x.sendResponseHeaders(404, -1);
        }
    }

    static void doPost(HttpExchange x) throws IOException {
        Map<?, ?> body = Map.of();
        try {
            byte[] raw = x.getRequestBody().readNBytes(1_000_000);
            if (new Json(new String(raw, StandardCharsets.UTF_8)).value() instanceof Map<?, ?> m) body = m;
        } catch (RuntimeException ignored) {
        }
        String path = x.getRequestURI().getPath();
        if (path.equals("/api/download")) {
            Job job = new Job();
            if (body.get("urls") instanceof List<?> urls) {
                for (Object u : urls) {
                    if (u instanceof String s && (s.toLowerCase().startsWith("http://") || s.toLowerCase().startsWith("https://")))
                        job.items.add(new Item(s));
                }
            }
            if (job.items.isEmpty()) {
                sendJson(x, 400, Map.of("error", "no urls"));
                return;
            }
            int quality = body.get("quality") instanceof Number n ? n.intValue() : 0;
            boolean audio = Boolean.TRUE.equals(body.get("audio"));
            String id = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            JOBS.put(id, job);
            Thread t = new Thread(() -> runJob(job, audio, quality));
            t.setDaemon(true);
            t.start();
            sendJson(x, 200, Map.of("id", id));
        } else if (path.equals("/api/delete")) {
            Path file = safeFile(String.valueOf(body.get("name")));
            if (file != null) Files.delete(file);
            sendJson(x, 200, Map.of("ok", true));
        } else {
            x.sendResponseHeaders(404, -1);
        }
    }

    static void handle(HttpExchange x) {
        try (x) {
            if (!checkAuth(x)) return;
            if (x.getRequestMethod().equals("GET")) doGet(x);
            else if (x.getRequestMethod().equals("POST")) doPost(x);
            else x.sendResponseHeaders(405, -1);
        } catch (IOException e) {
            // المتصفح سكّر الاتصال / client disconnected
        }
    }

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8"));
        ARGS = Arrays.asList(args);
        // كلمة السر (اختياري): متغير VD_PASSWORD أو  --password=xxxx
        String env = System.getenv("VD_PASSWORD");
        PASSWORD = env != null && !env.isEmpty() ? env
                : ARGS.stream().filter(a -> a.startsWith("--password=")).map(a -> a.substring(11)).findFirst().orElse("");

        YTDLP = findYtDlp();
        if (YTDLP == null) {
            System.out.println("yt-dlp is not installed / yt-dlp مو منصبة:  pip install -U yt-dlp  (or put yt-dlp.exe next to the program)");
            System.exit(1);
        }
        FFMPEG = findFfmpeg();
        Files.createDirectories(DL_DIR);

        boolean share = ARGS.contains("--share");
        HttpServer server = null;
        int port = PORT;
        int last = ARGS.contains("--strict-port") ? PORT : PORT + 10;
        for (; port <= last; port++) {
            try {
                server = HttpServer.create(new InetSocketAddress(share ? "0.0.0.0" : "127.0.0.1", port), 0);
                break;
            } catch (BindException e) {
                System.out.println("Port " + port + " is busy / المنفذ " + port + " مشغول، أجرب اللي بعده...");
            }
        }
        if (server == null) {
            System.out.println("No free port found / ما لقيت منفذ فاضي، سكّر النوافذ القديمة");
            System.exit(1);
        }
        server.createContext("/", VideoDownloaderPro::handle);
        server.setExecutor(Executors.newCachedThreadPool());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> RUNNING.forEach(p -> {
            p.descendants().forEach(ProcessHandle::destroy);
            p.destroy();
        })));
        server.start();

        System.out.println("=== Video Downloader HMAs v2.8 (Java) ===");
        System.out.println("Developed by Eng. Hussein Ali Saadoon  |  HMAs Software Company");
        System.out.println("Running / شغال:  http://localhost:" + port);
        System.out.println("Saved to / الحفظ في: " + DL_DIR);
        if (share) System.out.println("Phone / الموبايل (نفس الواي فاي):  http://" + lanIp() + ":" + port);
        System.out.println("Password protection: " + (PASSWORD.isEmpty() ? "OFF" : "ON"));
        System.out.println("yt-dlp: " + String.join(" ", YTDLP));
        System.out.println("ffmpeg: " + (FFMPEG != null ? FFMPEG : "NOT FOUND"));
        System.out.println("Stop: Ctrl+C");
        if (!share && !ARGS.contains("--no-browser")) openAppWindow("http://localhost:" + port);
    }

    static final String PAGE = """
<!doctype html>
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
  try { const txt = await navigator.clipboard.readText(); if (txt) $('urls').value = ($('urls').value.trim() ? $('urls').value.trim() + '\\n' : '') + txt.trim(); }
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
  const urls = $('urls').value.split('\\n').map(s => s.trim()).filter(Boolean);
  if (!urls.length) return alert(t('need_url'));
  if (urls.some(u => !/^https?:\\/\\//i.test(u))) return alert(t('bad_url'));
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
""";
}
