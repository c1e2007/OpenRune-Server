import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.net.BindException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * The OpenRune control panel backend: one file, run straight from source by the JDK, no build and
 * no dependencies. Serves web/ on loopback and runs the fixed list of build, cache and server jobs
 * declared in {@link #catalog()}; the page can only ask for one of those by id.
 *
 * Paths come from where this file lives, so it works from any checkout. Anything that differs per
 * machine goes in panel.properties beside it (see panel.properties.example).
 */
public class ControlPanel {
    static final int PORT = 8095;
    static final int GAME_PORT = 43594;
    static final int BRIDGE_PORT = 43612;
    static final int EDITOR_PORT = 8096;
    static final int STUDIO_PORT = 8097;
    static final String SERVER_MAIN = "org.rsmod.server.app.GameServerKt";

    static Path home, repo, web, serverLog, helperLog, history;
    static Properties cfg = new Properties();
    static boolean windows = System.getProperty("os.name").toLowerCase().contains("win");

    public static void main(String[] args) throws Exception {
        home = Path.of(System.getProperty("panel.home", ".")).toAbsolutePath().normalize();
        repo = home.getParent().getParent();
        web = home.resolve("web");
        serverLog = repo.resolve("server.log");
        helperLog = home.resolve("helpers.log");
        history = home.resolve("timings.properties");
        Path local = home.resolve("panel.properties");
        if (Files.isRegularFile(local)) try (var in = Files.newInputStream(local)) { cfg.load(in); }
        if (Files.isRegularFile(history)) try (var in = Files.newInputStream(history)) { timings.load(in); }

        HttpServer http;
        try {
            http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        } catch (BindException alreadyOpen) {
            openWindow();
            return;
        }
        http.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        http.createContext("/", ControlPanel::handle);
        http.start();
        log("panel", "info", "Control panel ready. Repo: " + repo);
        startThread("server-log", ControlPanel::tailServerLog);
        startThread("idle-exit", ControlPanel::exitWhenClosed);
        if (!Boolean.getBoolean("panel.noWindow")) openWindow();
        Thread.currentThread().join();
    }

    // ---- settings ------------------------------------------------------------------------------

    static String javaHome() { return cfg.getProperty("javaHome", System.getProperty("java.home")); }
    static Path rsprox() { return Path.of(cfg.getProperty("rsproxDir", repo.resolveSibling("RSProx").toString())); }
    static Path mapEditor() { return Path.of(cfg.getProperty("mapEditorDir", repo.resolveSibling("OSRS-Map-Editor").toString())); }
    static String cs2Bundles() {
        String appdata = System.getenv("APPDATA");
        String dflt = appdata == null ? "" : Path.of(appdata, "openrune", "cs2-local").toUri().toString();
        return cfg.getProperty("cs2Bundles", dflt);
    }
    static List<String> gradleArgs() {
        return List.of("--no-configuration-cache",
            "--max-workers=" + cfg.getProperty("gradleWorkers", "2"),
            "-Dorg.gradle.jvmargs=" + cfg.getProperty("gradleJvm", "-Xmx1200m -XX:MaxMetaspaceSize=448m"),
            "-Pkotlin.compiler.execution.strategy=in-process",
            "--console=plain");
    }
    static String[] serverJvm() {
        return cfg.getProperty("serverJvm", "-XX:AutoBoxCacheMax=65535 -Xms512m -Xmx4g -XX:MinHeapFreeRatio=5 -XX:MaxHeapFreeRatio=20 -XX:+G1PeriodicGCInvokesConcurrent -XX:G1PeriodicGCInterval=15000").trim().split("\\s+");
    }
    /** Map squares the editor always exports that must never reach the server. */
    static String[] neverExport() { return cfg.getProperty("neverExport", "48_42,98_200,98_201").split(","); }

    // ---- the jobs ------------------------------------------------------------------------------

    interface Work { void run(Step self) throws Exception; }

    static final class Step {
        final String name; final List<String> command; final Map<String, String> env; final Work work;
        Step(String name, List<String> command, Map<String, String> env) { this.name = name; this.command = command; this.env = env; this.work = null; }
        Step(String name, Work work) { this.name = name; this.command = null; this.env = Map.of(); this.work = work; }
        // runtime
        volatile String state = "pending"; volatile long started, took;
    }

    static final class Action {
        final String id, group, title, desc; final java.util.function.Supplier<List<Step>> steps;
        boolean stopsServer, stopsHelpers, primary;
        Action(String id, String group, String title, String desc, java.util.function.Supplier<List<Step>> steps) {
            this.id = id; this.group = group; this.title = title; this.desc = desc; this.steps = steps;
        }
        Action downtime() { stopsServer = true; return this; }
        Action closesTools() { stopsHelpers = true; return this; }
        Action main() { primary = true; return this; }
    }

    @SafeVarargs static List<Step> seq(List<Step>... parts) { List<Step> all = new ArrayList<>(); for (List<Step> p : parts) all.addAll(p); return all; }

    static Step gradle(String name, String... tasks) { return gradle(name, Map.of(), tasks); }
    static Step gradle(String name, Map<String, String> env, String... tasks) {
        List<String> cmd = gradlew();
        cmd.addAll(List.of(tasks));
        cmd.addAll(gradleArgs());
        return new Step(name, cmd, env);
    }

    static List<String> gradlew() {
        return new ArrayList<>(windows ? List.of("cmd", "/c", repo.resolve("gradlew.bat").toString()) : List.of(repo.resolve("gradlew").toString()));
    }

    static List<Step> stopGradle() { return List.of(gradle("Free memory (stop Gradle)", "--stop")); }
    static List<Step> exportMaps() {
        return List.of(gradle("Export map edits", ":content:areas:custom-maps:custom-maps-pack:exportMaps"),
            new Step("Drop squares that must not ship", s -> {
                Path maps = repo.resolve("content/areas/custom-maps/pack/src/main/resources/pack/maps");
                for (String sq : neverExport()) {
                    Path d = maps.resolve(sq.trim());
                    if (Files.isDirectory(d)) { deleteTree(d); log("build", "info", "  removed " + sq + " from the map pack"); }
                }
            }));
    }
    static List<Step> createBosses() { return List.of(gradle("Create custom bosses", ":content:bosses:custom-bosses:custom-bosses-pack:createBosses")); }
    static List<Step> buildCache() {
        return seq(stopGradle(), List.of(gradle("Build cache",
            Map.of("JAVA_TOOL_OPTIONS", "-Dopenrune.cs2.bundles=" + cs2Bundles()),
            ":or-cache:mergePluginGamevals", ":or-cache:buildCache", "--no-build-cache")));
    }
    static List<Step> buildServer() { return List.of(gradle("Build server", ":server:app:installDist")); }
    static List<Step> bakeModels() {
        return List.of(
            gradle("Bake caged folk", ":tools:npc-editor:cagedFolk"),
            gradle("Bake Cloud Titan", ":tools:npc-editor:cloudTitan"),
            gradle("Bake stage singer", ":tools:npc-editor:amphitheatreSinger", "-PsingerOut=content/areas/home-city/pack/src/main/resources/pack/models"));
    }

    static List<Action> catalog() {
        List<Action> a = new ArrayList<>();
        // the everyday ones
        a.add(new Action("everything", "Ship", "Update everything",
            "Export map edits, create bosses, build the cache and server, then start it.",
            () -> seq(stopServerSteps(), stopTools(), exportMaps(), createBosses(), buildCache(), buildServer(), stopGradle(), startServerSteps())).downtime().closesTools().main());
        a.add(new Action("code", "Ship", "Code update",
            "After Kotlin changes only: build the server and restart it.",
            () -> seq(stopServerSteps(), buildServer(), stopGradle(), startServerSteps())).downtime());
        a.add(new Action("content", "Ship", "Cache and code update",
            "After new models, configs or anims: build the cache and server, then restart. Skips the map export.",
            () -> seq(stopServerSteps(), stopTools(), buildCache(), buildServer(), stopGradle(), startServerSteps())).downtime().closesTools());
        a.add(new Action("mapedit", "Ship", "Apply in-game map edit",
            "Write your latest Tile Painter export into the map (backed up first), then build and restart.",
            () -> seq(stopServerSteps(), stopTools(), applyMapEdit(), exportMaps(), buildCache(), buildServer(), stopGradle(), startServerSteps())).downtime().closesTools());
        // no downtime
        a.add(new Action("stage", "Zero downtime", "Prepare update",
            "Export map edits and compile into a staging folder. The running server isn't touched.",
            () -> seq(exportMaps(), List.of(gradle("Build server (staged)", ":server:app:stageDist")), stopGradle())));
        a.add(new Action("applystaged", "Zero downtime", "Apply prepared update",
            "Stop the server, build the cache, swap in the staged build, start. About a minute down.",
            () -> seq(stopServerSteps(), stopTools(), buildCache(), List.of(swapStaged()), stopGradle(), startServerSteps())).downtime().closesTools());
        // single steps
        a.add(new Action("exportmaps", "Single steps", "Export map edits", "Copy squares changed in the map editor into the server's map pack.", ControlPanel::exportMaps));
        a.add(new Action("bosses", "Single steps", "Create custom bosses", "Turn the boss TOMLs into NPCs.", ControlPanel::createBosses));
        a.add(new Action("bake", "Single steps", "Bake custom NPC models", "Re-bake caged folk, the Cloud Titan and the stage singer into their packs.", ControlPanel::bakeModels));
        a.add(new Action("cache", "Single steps", "Build cache", "Pack models, configs, maps and the world map.",
            () -> seq(stopServerSteps(), stopTools(), buildCache(), stopGradle())).downtime().closesTools());
        a.add(new Action("cachefull", "Single steps", "Build cache (full repack)", "Same, but also repacks the server's own tables. Use after new anims or if a seq goes missing.",
            () -> seq(stopServerSteps(), stopTools(), List.of(new Step("Clear incremental data", s -> deleteTree(repo.resolve(".data/cache/incremental_server")))), buildCache(), stopGradle())).downtime().closesTools());
        a.add(new Action("server", "Single steps", "Build server", "Compile the server. Doesn't restart it.",
            () -> seq(stopServerSteps(), buildServer(), stopGradle())).downtime());
        // server controls (drawn on the server card, not in the list)
        a.add(new Action("start", "Server", "Start", "Start the game server.", ControlPanel::startServerSteps));
        a.add(new Action("stop", "Server", "Stop", "Stop the game server.", ControlPanel::stopServerSteps).downtime());
        a.add(new Action("restart", "Server", "Restart", "Stop the game server and start it again.", () -> seq(stopServerSteps(), startServerSteps())).downtime());
        // fixes
        a.add(new Action("gradlestop", "Fixes", "Free memory", "Stop background Gradle processes.", ControlPanel::stopGradle));
        a.add(new Action("clientcache", "Fixes", "Clear client cache", "Move the client's cache aside so it downloads fresh. Close the client first.",
            () -> List.of(new Step("Clear client cache", ControlPanel::clearClientCache))));
        return a;
    }

    // ---- job steps that aren't commands --------------------------------------------------------

    static List<Step> stopServerSteps() {
        return List.of(new Step("Stop server", s -> {
            String script = "$ProgressPreference = 'SilentlyContinue'; $p = Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -like '*" + SERVER_MAIN + "*' }; "
                + "if ($p) { $p | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }; 'server stopped' } else { 'server was not running' }";
            String encoded = java.util.Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            int code = exec(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded), Map.of());
            if (code != 0) throw new IOException("Couldn't stop the server (exit code " + code + ").");
            for (int i = 0; i < 40 && portOpen(GAME_PORT); i++) Thread.sleep(250);
            if (portOpen(GAME_PORT)) throw new IOException("The server is still running on port " + GAME_PORT + ".");
            for (int i = 0; i < 4; i++) { try { Files.write(serverLog, new byte[0]); break; } catch (IOException locked) { Thread.sleep(500); } }
            serverLogPos = 0;
        }));
    }

    static List<Step> stopTools() {
        return List.of(new Step("Close NPC editor and Map Studio", s -> {
            stopPort(EDITOR_PORT);
            stopPort(STUDIO_PORT);
        }));
    }

    static List<Step> startServerSteps() {
        return List.of(new Step("Start server", s -> {
            if (portOpen(GAME_PORT)) { log("build", "info", "  the server is already running."); return; }
            Path lib = repo.resolve("server/app/build/install/app/lib");
            if (!Files.isDirectory(lib)) throw new IOException("No server build yet. Run Build server first.");
            Files.write(serverLog, new byte[0]);
            serverLogPos = 0;
            List<String> cmd = new ArrayList<>();
            cmd.add(Path.of(javaHome(), "bin", windows ? "java.exe" : "java").toString());
            cmd.addAll(List.of(serverJvm()));
            cmd.addAll(List.of("-cp", "server/app/build/install/app/lib/*", SERVER_MAIN));
            ProcessBuilder pb = new ProcessBuilder(cmd).directory(repo.toFile())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(serverLog.toFile()));
            pb.environment().put("JAVA_HOME", javaHome());
            pb.environment().remove("JAVA_TOOL_OPTIONS");
            Process p = pb.start();
            s.started = System.currentTimeMillis();
            log("build", "info", "  waiting for the server to come up...");
            long deadline = System.currentTimeMillis() + 300_000;
            while (System.currentTimeMillis() < deadline) {
                checkCancelled();
                if (!p.isAlive()) throw new IOException("The server exited during startup. See the Server tab.");
                if (Files.readString(serverLog, StandardCharsets.ISO_8859_1).contains("Server ready")) return;
                Thread.sleep(700);
            }
            throw new IOException("The server didn't report ready within 5 minutes. See the Server tab.");
        }));
    }

    static Step swapStaged() {
        return new Step("Swap in the staged build", s -> {
            Path staged = repo.resolve("server/app/build/staged/app"), install = repo.resolve("server/app/build/install/app");
            if (!Files.isDirectory(staged.resolve("lib"))) throw new IOException("No prepared update found. Run Prepare update first.");
            deleteTree(install);
            try (var walk = Files.walk(staged)) {
                for (Path f : (Iterable<Path>) walk::iterator) {
                    Path to = install.resolve(staged.relativize(f).toString());
                    if (Files.isDirectory(f)) Files.createDirectories(to);
                    else Files.copy(f, to, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        });
    }

    /** Starts Map Studio just long enough to apply the plugin's latest export to the editor's cache. */
    static List<Step> applyMapEdit() {
        return List.of(new Step("Apply Tile Painter export", s -> {
            Path export = Path.of(System.getProperty("user.home"), ".rlcustom", "tile-painter", "exports", "latest.json");
            if (!Files.isRegularFile(export)) throw new IOException("No export found. In game, press Export in Tile Painter first.");
            Process studio = startStudio();
            try {
                for (int i = 0; i < 120 && !portOpen(STUDIO_PORT); i++) {
                    if (!studio.isAlive()) throw new IOException("Map Studio didn't start. See " + helperLog);
                    Thread.sleep(500);
                }
                HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + STUDIO_PORT + "/api/painter/apply").openConnection();
                c.setRequestMethod("POST");
                c.setReadTimeout(300_000);
                int code = c.getResponseCode();
                try (var in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                    String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    log("build", code < 400 ? "info" : "error", "  " + body);
                    if (code >= 400) throw new IOException("Map Studio refused the export.");
                }
            } finally {
                stopPort(STUDIO_PORT);
            }
        }));
    }

    static void clearClientCache(Step self) throws Exception {
        if (processRunning("RuneLite")) throw new IOException("Close the game client first, then try again.");
        Path cache = Path.of(System.getProperty("user.home"), ".rlcustom", "jagexcache", "oldschool", "LIVE");
        if (!Files.isDirectory(cache)) { log("build", "info", "  no client cache at " + cache); return; }
        Path moved = cache.resolveSibling("LIVE.old-" + new SimpleDateFormat("MMdd-HHmm").format(new Date()));
        Files.move(cache, moved);
        log("build", "info", "  moved to " + moved + ". The next launch downloads it fresh.");
    }

    // ---- the tools (long-running helpers, not jobs) ----------------------------------------------

    static Process startStudio() throws IOException {
        Path me = mapEditor();
        String cp = me.resolve("studio/classes") + File.pathSeparator + me.resolve("target/osrs-map-editor-1.0.0-shaded.jar");
        Path data = repo.resolve(".data/map-editor");
        return helper(me, Map.of(), List.of(Path.of(javaHome(), "bin", "java").toString(), "-Xmx1500m", "-cp", cp, "net.runelite.cache.editor.MapStudio",
            data.resolve("cache").toString(), data.resolve("xteas.json").toString(), me.resolve("studio/web").toString(), data.resolve("studio-backups").toString(), String.valueOf(STUDIO_PORT)));
    }

    static Process helper(Path dir, Map<String, String> env, List<String> cmd) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(helperLog.toFile()));
        pb.environment().put("JAVA_HOME", javaHome());
        pb.environment().remove("JAVA_TOOL_OPTIONS");
        pb.environment().putAll(env);
        return pb.start();
    }

    static void toolOpen(String id) throws Exception {
        switch (id) {
            case "rsprox" -> {
                Path jar = rsprox().resolve("rsprox-launcher.jar");
                if (!Files.isRegularFile(jar)) throw new IOException("No RSProx at " + jar);
                // no -ea: the client's map loading asserts on tiles it otherwise tolerates, and crashes at login
                helper(rsprox(), Map.of(), List.of(Path.of(javaHome(), "bin", "java").toString(), "-jar", "rsprox-launcher.jar"));
                log("panel", "info", "Opening RSProx...");
            }
            case "editor" -> {
                if (portOpen(EDITOR_PORT)) { browse("http://localhost:" + EDITOR_PORT); return; }
                List<String> cmd = gradlew();
                cmd.add(":tools:npc-editor:runEditor");
                cmd.addAll(gradleArgs());
                helper(repo, Map.of(), cmd);
                log("panel", "info", "Starting the NPC editor. It opens when ready (about 30 seconds).");
                openWhenUp(EDITOR_PORT);
            }
            case "studio" -> {
                if (portOpen(STUDIO_PORT)) { browse("http://localhost:" + STUDIO_PORT); return; }
                startStudio();
                log("panel", "info", "Starting Map Studio. It opens when ready.");
                openWhenUp(STUDIO_PORT);
            }
            case "folder-logs" -> browseFile(repo);
            default -> throw new IOException("Unknown tool " + id);
        }
    }

    static void toolStop(String id) throws Exception {
        switch (id) {
            case "editor" -> stopPort(EDITOR_PORT);
            case "studio" -> stopPort(STUDIO_PORT);
            default -> throw new IOException("Can't stop " + id);
        }
        log("panel", "info", "Stopped " + id + ".");
    }

    static void openWhenUp(int port) {
        startThread("open-" + port, () -> {
            for (int i = 0; i < 300; i++) {
                if (portOpen(port)) { browse("http://localhost:" + port); return; }
                Thread.sleep(1000);
            }
        });
    }

    // ---- the job runner --------------------------------------------------------------------------

    static final class Job {
        final Action action; final List<Step> steps; final long started = System.currentTimeMillis();
        volatile String state = "running"; volatile String error; volatile long ended; volatile Process proc; volatile boolean cancelled;
        Job(Action a, List<Step> s) { action = a; steps = s; }
    }

    static volatile Job job;
    static final Properties timings = new Properties();

    static synchronized String start(String id) {
        Job j = job;
        if (j != null && j.state.equals("running")) return "Busy with " + j.action.title;
        Action a = catalog().stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
        if (a == null) return "Unknown action";
        Job n = new Job(a, a.steps.get());
        job = n;
        startThread("job", () -> runJob(n));
        return null;
    }

    static void runJob(Job j) {
        log("build", "head", j.action.title);
        pushJob();
        try {
            for (Step s : j.steps) {
                checkCancelled();
                s.state = "running"; s.started = System.currentTimeMillis();
                log("build", "step", s.name);
                pushJob();
                if (s.work != null) s.work.run(s);
                else run(j, s);
                s.state = "done"; s.took = System.currentTimeMillis() - s.started;
                timings.setProperty(s.name, String.valueOf(s.took));
                pushJob();
            }
            j.state = "done";
            log("build", "ok", j.action.title + " finished in " + mins(System.currentTimeMillis() - j.started));
        } catch (Throwable t) {
            for (Step s : j.steps) if (s.state.equals("running")) { s.state = "failed"; s.took = System.currentTimeMillis() - s.started; }
            if (j.cancelled) {
                j.state = "cancelled";
                log("build", "warn", "Cancelled.");
            } else {
                j.state = "failed";
                j.error = t.getMessage() == null ? t.toString() : t.getMessage();
                log("build", "error", j.error);
            }
        } finally {
            j.ended = System.currentTimeMillis();
            pushJob();
            try (var out = Files.newOutputStream(history)) { timings.store(out, null); } catch (IOException ignored) { }
        }
    }

    static void checkCancelled() throws InterruptedException {
        Job j = job;
        if (j != null && j.cancelled) throw new InterruptedException("cancelled");
    }

    static void run(Job j, Step s) throws Exception {
        int code = exec(s.command, s.env);
        if (j.cancelled) throw new InterruptedException("cancelled");
        if (code != 0) throw new IOException(s.name + " failed (exit code " + code + ").");
    }

    static int exec(List<String> cmd, Map<String, String> env) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(repo.toFile()).redirectErrorStream(true);
        pb.environment().put("JAVA_HOME", javaHome());
        pb.environment().putAll(env);
        Process p = pb.start();
        Job j = job;
        if (j != null) j.proc = p;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) log("build", classify(line), line);
        }
        return p.waitFor();
    }

    static String classify(String l) {
        String t = l.trim();
        if (t.startsWith("e: ") || t.startsWith("* What went wrong") || t.contains("BUILD FAILED") || t.contains("FAILED") || t.startsWith("error:") || t.contains(": error:")) return "error";
        if (t.startsWith("w: ") || t.startsWith("warning:")) return "warn";
        if (t.contains("BUILD SUCCESSFUL")) return "ok";
        if (t.startsWith("> Task") || t.startsWith("> Configure")) return "task";
        return "info";
    }

    static void cancel() {
        Job j = job;
        if (j == null || !j.state.equals("running")) return;
        j.cancelled = true;
        Process p = j.proc;
        if (p != null && p.isAlive()) {
            try {
                if (windows) new ProcessBuilder("taskkill", "/T", "/F", "/PID", String.valueOf(p.pid())).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
                else p.destroyForcibly();
            } catch (Exception ignored) { }
        }
    }

    // ---- live events -----------------------------------------------------------------------------

    static final CopyOnWriteArrayList<OutputStream> clients = new CopyOnWriteArrayList<>();
    static final Deque<String> backlog = new ArrayDeque<>();
    static volatile long lastClient = System.currentTimeMillis();

    static void log(String stream, String level, String text) {
        String ev = "event: log\ndata: {\"s\":" + q(stream) + ",\"l\":" + q(level) + ",\"t\":" + q(text) + "}\n\n";
        synchronized (backlog) {
            backlog.addLast(ev);
            while (backlog.size() > 4000) backlog.removeFirst();
        }
        broadcast(ev);
    }

    static void pushJob() { broadcast("event: job\ndata: " + jobJson() + "\n\n"); }

    static void broadcast(String ev) {
        byte[] b = ev.getBytes(StandardCharsets.UTF_8);
        for (OutputStream o : clients) {
            try { synchronized (o) { o.write(b); o.flush(); } }
            catch (IOException gone) { clients.remove(o); }
        }
    }

    static String jobJson() {
        Job j = job;
        if (j == null) return "null";
        StringBuilder sb = new StringBuilder("{\"id\":" + q(j.action.id) + ",\"title\":" + q(j.action.title) + ",\"state\":" + q(j.state)
            + ",\"started\":" + j.started + ",\"ended\":" + j.ended + ",\"error\":" + (j.error == null ? "null" : q(j.error)) + ",\"now\":" + System.currentTimeMillis() + ",\"steps\":[");
        for (int i = 0; i < j.steps.size(); i++) {
            Step s = j.steps.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"name\":").append(q(s.name)).append(",\"state\":").append(q(s.state)).append(",\"took\":").append(s.took)
                .append(",\"started\":").append(s.started).append(",\"typical\":").append(timings.getProperty(s.name, "0")).append('}');
        }
        return sb.append("]}").toString();
    }

    static long serverLogPos;

    static void tailServerLog() throws Exception {
        if (Files.isRegularFile(serverLog)) serverLogPos = Math.max(0, Files.size(serverLog) - 40_000);
        StringBuilder partial = new StringBuilder();
        while (true) {
            Thread.sleep(500);
            if (!Files.isRegularFile(serverLog)) continue;
            try (RandomAccessFile f = new RandomAccessFile(serverLog.toFile(), "r")) {
                if (f.length() < serverLogPos) serverLogPos = 0;
                if (f.length() == serverLogPos) continue;
                f.seek(serverLogPos);
                byte[] buf = new byte[(int) Math.min(f.length() - serverLogPos, 1 << 20)];
                int n = f.read(buf);
                serverLogPos += n;
                partial.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                int nl;
                while ((nl = partial.indexOf("\n")) >= 0) {
                    String line = partial.substring(0, nl).stripTrailing();
                    partial.delete(0, nl + 1);
                    String up = line.toUpperCase();
                    log("server", up.contains("[ERROR]") || up.contains("EXCEPTION") ? "error" : up.contains("[WARN]") ? "warn" : line.contains("Server ready") ? "ok" : "info", line);
                }
            } catch (IOException ignored) { }
        }
    }

    /** Leaves once the window has been closed for a while and nothing is building. The game server keeps running. */
    static void exitWhenClosed() throws Exception {
        while (true) {
            Thread.sleep(5000);
            if (!clients.isEmpty()) lastClient = System.currentTimeMillis();
            Job j = job;
            boolean busy = j != null && j.state.equals("running");
            if (!busy && System.currentTimeMillis() - lastClient > 30_000) System.exit(0);
        }
    }

    // ---- http ------------------------------------------------------------------------------------

    static void handle(HttpExchange ex) {
        try {
            String host = ex.getRequestHeaders().getFirst("Host");
            if (host == null || !(host.equals("127.0.0.1:" + PORT) || host.equals("localhost:" + PORT))) { send(ex, 403, "text/plain", "Forbidden"); return; }
            String path = ex.getRequestURI().getPath();
            boolean post = ex.getRequestMethod().equals("POST");
            // a custom header means other sites can't trigger jobs from a browser
            if (post && ex.getRequestHeaders().getFirst("X-Panel") == null) { send(ex, 403, "text/plain", "Forbidden"); return; }
            String id = query(ex, "id");
            switch (path) {
                case "/api/events" -> { events(ex); return; }
                case "/api/state" -> send(ex, 200, "application/json", stateJson());
                case "/api/actions" -> send(ex, 200, "application/json", actionsJson());
                case "/api/run" -> {
                    String err = post ? start(id) : "POST only";
                    send(ex, err == null ? 200 : 409, "application/json", "{\"error\":" + (err == null ? "null" : q(err)) + "}");
                }
                case "/api/cancel" -> { if (post) cancel(); send(ex, 200, "application/json", "{}"); }
                case "/api/tool/open" -> { if (post) toolOpen(id); send(ex, 200, "application/json", "{}"); }
                case "/api/tool/stop" -> { if (post) toolStop(id); send(ex, 200, "application/json", "{}"); }
                case "/api/fs/list" -> send(ex, 200, "application/json", fsList(query(ex, "path")));
                case "/api/fs/read" -> send(ex, 200, "application/json", fsRead(query(ex, "path")));
                case "/api/fs/stat" -> send(ex, 200, "application/json", "{\"mtime\":" + Files.getLastModifiedTime(inRepo(query(ex, "path"))).toMillis() + "}");
                case "/api/fs/raw" -> fsRaw(ex, query(ex, "path"));
                case "/api/fs/find" -> send(ex, 200, "application/json", fsFind(query(ex, "q")));
                case "/api/fs/grep" -> send(ex, 200, "application/json", fsGrep(query(ex, "q"), "1".equals(query(ex, "regex")), "1".equals(query(ex, "case"))));
                case "/api/fs/write", "/api/fs/create", "/api/fs/rename", "/api/fs/delete", "/api/fs/open", "/api/fs/reveal" -> {
                    if (!post) { send(ex, 405, "text/plain", "POST only"); return; }
                    fsChange(ex, path, query(ex, "path"));
                }
                default -> staticFile(ex, path);
            }
        } catch (Exception e) {
            try { send(ex, 500, "application/json", "{\"error\":" + q(String.valueOf(e.getMessage())) + "}"); } catch (IOException ignored) { }
        }
    }

    static void events(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().add("Content-Type", "text/event-stream; charset=utf-8");
        ex.getResponseHeaders().add("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, 0);
        OutputStream out = ex.getResponseBody();
        StringBuilder first = new StringBuilder();
        synchronized (backlog) { backlog.forEach(first::append); }
        first.append("event: job\ndata: ").append(jobJson()).append("\n\n");
        out.write(first.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
        clients.add(out);
        lastClient = System.currentTimeMillis();
        // this thread keeps the stream open, pinging so a closed window is noticed
        try {
            while (clients.contains(out)) {
                Thread.sleep(5000);
                synchronized (out) { out.write(":\n\n".getBytes()); out.flush(); }
            }
        } catch (Exception gone) {
            clients.remove(out);
        }
    }

    static void staticFile(HttpExchange ex, String path) throws IOException {
        if (path.equals("/")) path = "/index.html";
        Path f = web.resolve(path.substring(1)).normalize();
        if (!f.startsWith(web) || !Files.isRegularFile(f)) { send(ex, 404, "text/plain", "Not found"); return; }
        String type = path.endsWith(".css") ? "text/css" : path.endsWith(".js") ? "text/javascript" : path.endsWith(".svg") ? "image/svg+xml" : "text/html";
        send(ex, 200, type + "; charset=utf-8", Files.readAllBytes(f));
    }

    static void send(HttpExchange ex, int code, String type, String body) throws IOException { send(ex, code, type, body.getBytes(StandardCharsets.UTF_8)); }
    static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().add("Content-Type", type);
        ex.getResponseHeaders().add("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(body); }
    }

    static String query(HttpExchange ex, String key) {
        String raw = ex.getRequestURI().getRawQuery();
        if (raw == null) return null;
        for (String part : raw.split("&")) if (part.startsWith(key + "=")) return URLDecoder.decode(part.substring(key.length() + 1), StandardCharsets.UTF_8);
        return null;
    }

    static String actionsJson() {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Action a : catalog()) {
            if (!first) sb.append(',');
            first = false;
            long est = 0;
            List<Step> steps = a.steps.get();
            for (Step s : steps) est += Long.parseLong(timings.getProperty(s.name, "0"));
            sb.append("{\"id\":").append(q(a.id)).append(",\"group\":").append(q(a.group)).append(",\"title\":").append(q(a.title)).append(",\"desc\":").append(q(a.desc))
                .append(",\"stopsServer\":").append(a.stopsServer).append(",\"stopsTools\":").append(a.stopsHelpers).append(",\"primary\":").append(a.primary)
                .append(",\"est\":").append(est).append(",\"steps\":").append(steps.size()).append('}');
        }
        return sb.append(']').toString();
    }

    static String stateJson() {
        var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return "{\"repo\":" + q(repo.getFileName().toString()) + ",\"repoPath\":" + q(repo.toString()) + ",\"branch\":" + q(branch())
            + ",\"game\":" + portOpen(GAME_PORT) + ",\"bridge\":" + portOpen(BRIDGE_PORT) + ",\"editor\":" + portOpen(EDITOR_PORT) + ",\"studio\":" + portOpen(STUDIO_PORT)
            + ",\"rsprox\":" + processRunning("RuneLite") + ",\"players\":" + connections(GAME_PORT) + ",\"exportReady\":" + Files.isRegularFile(Path.of(System.getProperty("user.home"), ".rlcustom", "tile-painter", "exports", "latest.json"))
            + ",\"ramTotal\":" + os.getTotalMemorySize() + ",\"ramFree\":" + os.getFreeMemorySize() + ",\"job\":" + jobJson() + "}";
    }

    // ---- files -------------------------------------------------------------------------------------
    // Everything here stays inside the repo: paths are relative to it, and anything that resolves
    // outside it (.., symlinks) is refused. Nothing is ever hard-deleted: delete goes to the Recycle Bin.

    static final long MAX_TEXT = 8L << 20;
    static final java.util.Set<String> SKIP = java.util.Set.of(".git", "build", ".gradle", ".kotlin", ".idea", "node_modules", "out", ".data");
    static final java.util.Set<String> IMAGES = java.util.Set.of("png", "jpg", "jpeg", "gif", "webp", "bmp");

    static Path inRepo(String rel) throws IOException {
        Path p = (rel == null || rel.isEmpty() ? repo : repo.resolve(rel)).normalize();
        if (!p.startsWith(repo)) throw new IOException("That's outside the repo.");
        Path existing = p;
        while (!Files.exists(existing)) existing = existing.getParent();
        if (!existing.toRealPath().startsWith(repo.toRealPath())) throw new IOException("That's outside the repo.");
        return p;
    }

    static Path writable(String rel) throws IOException {
        Path p = inRepo(rel);
        if (p.equals(repo)) throw new IOException("That's the repo itself.");
        if (repo.relativize(p).startsWith(".git")) throw new IOException("Git's own files can't be changed from here.");
        return p;
    }

    static String relPath(Path p) { return repo.relativize(p).toString().replace('\\', '/'); }

    static String fsList(String rel) throws IOException {
        List<Path> kids;
        try (var dir = Files.list(inRepo(rel))) { kids = new ArrayList<>(dir.toList()); }
        kids.removeIf(k -> k.getFileName().toString().equals(".git"));
        kids.sort((a, b) -> {
            boolean da = Files.isDirectory(a), db = Files.isDirectory(b);
            return da != db ? (da ? -1 : 1) : a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
        });
        StringBuilder sb = new StringBuilder("[");
        for (Path k : kids) {
            boolean d = Files.isDirectory(k);
            if (sb.length() > 1) sb.append(',');
            sb.append("{\"name\":").append(q(k.getFileName().toString())).append(",\"path\":").append(q(relPath(k))).append(",\"dir\":").append(d)
                .append(",\"dim\":").append(d && SKIP.contains(k.getFileName().toString())).append(",\"size\":").append(d ? 0 : Files.size(k)).append('}');
        }
        return sb.append(']').toString();
    }

    static String fsRead(String rel) throws IOException {
        Path p = inRepo(rel);
        String name = p.getFileName().toString().toLowerCase();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        long size = Files.size(p), mtime = Files.getLastModifiedTime(p).toMillis();
        String head = "{\"path\":" + q(relPath(p)) + ",\"size\":" + size + ",\"mtime\":" + mtime + ",\"writable\":" + Files.isWritable(p);
        if (IMAGES.contains(ext)) return head + ",\"kind\":\"image\"}";
        if (size > MAX_TEXT) return head + ",\"kind\":\"large\"}";
        byte[] b = Files.readAllBytes(p);
        for (int i = 0; i < Math.min(b.length, 8192); i++) if (b[i] == 0) return head + ",\"kind\":\"binary\"}";
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString();
        } catch (java.nio.charset.CharacterCodingException notUtf8) {
            return head + ",\"kind\":\"binary\"}";
        }
        return head + ",\"kind\":\"text\",\"text\":" + q(text) + "}";
    }

    static void fsRaw(HttpExchange ex, String rel) throws IOException {
        Path p = inRepo(rel);
        String name = p.getFileName().toString().toLowerCase();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        if (!IMAGES.contains(ext)) { send(ex, 403, "text/plain", "Images only"); return; }
        send(ex, 200, "image/" + (ext.equals("jpg") ? "jpeg" : ext), Files.readAllBytes(p));
    }

    static void fsChange(HttpExchange ex, String what, String rel) throws Exception {
        switch (what) {
            case "/api/fs/write" -> {
                Path p = writable(rel);
                byte[] body = ex.getRequestBody().readAllBytes();
                String expected = query(ex, "mtime");
                // someone else (a build, an editor, me) changed it since it was opened: let the person decide
                if (expected != null && Files.exists(p) && Files.getLastModifiedTime(p).toMillis() != Long.parseLong(expected)) {
                    send(ex, 409, "application/json", "{\"error\":\"changed\"}");
                    return;
                }
                Path tmp = p.resolveSibling("." + p.getFileName() + ".panel-tmp");
                Files.write(tmp, body);
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                send(ex, 200, "application/json", "{\"mtime\":" + Files.getLastModifiedTime(p).toMillis() + "}");
                return;
            }
            case "/api/fs/create" -> {
                Path p = writable(rel);
                if (Files.exists(p)) throw new IOException("That already exists.");
                if ("1".equals(query(ex, "dir"))) Files.createDirectories(p);
                else { Files.createDirectories(p.getParent()); Files.createFile(p); }
            }
            case "/api/fs/rename" -> {
                Path from = writable(rel), to = writable(query(ex, "to"));
                if (Files.exists(to)) throw new IOException("That name is taken.");
                Files.createDirectories(to.getParent());
                Files.move(from, to);
            }
            case "/api/fs/delete" -> {
                Path p = writable(rel);
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)) throw new IOException("This machine has no Recycle Bin to send it to.");
                if (!Desktop.getDesktop().moveToTrash(p.toFile())) throw new IOException("Windows wouldn't move it to the Recycle Bin.");
            }
            case "/api/fs/open" -> browseFile(inRepo(rel));
            case "/api/fs/reveal" -> new ProcessBuilder("explorer.exe", "/select," + inRepo(rel)).start();
            default -> throw new IOException("Unknown");
        }
        findIndex = null;
        send(ex, 200, "application/json", "{}");
    }

    static volatile List<String> findIndex;
    static volatile long findIndexAt;

    /** Every source file in the repo, without build output and the cache data. */
    static List<Path> sourceFiles() throws IOException {
        List<Path> out = new ArrayList<>();
        Files.walkFileTree(repo, new java.nio.file.SimpleFileVisitor<>() {
            @Override public java.nio.file.FileVisitResult preVisitDirectory(Path d, java.nio.file.attribute.BasicFileAttributes a) {
                return !d.equals(repo) && SKIP.contains(d.getFileName().toString()) ? java.nio.file.FileVisitResult.SKIP_SUBTREE : java.nio.file.FileVisitResult.CONTINUE;
            }
            @Override public java.nio.file.FileVisitResult visitFile(Path f, java.nio.file.attribute.BasicFileAttributes a) { out.add(f); return java.nio.file.FileVisitResult.CONTINUE; }
            @Override public java.nio.file.FileVisitResult visitFileFailed(Path f, IOException e) { return java.nio.file.FileVisitResult.CONTINUE; }
        });
        return out;
    }

    static String fsFind(String query) throws IOException {
        if (findIndex == null || System.currentTimeMillis() - findIndexAt > 60_000) {
            List<String> all = new ArrayList<>();
            for (Path f : sourceFiles()) all.add(relPath(f));
            findIndex = all;
            findIndexAt = System.currentTimeMillis();
        }
        String q = query == null ? "" : query.toLowerCase().replace('\\', '/');
        List<String> scored = new ArrayList<>();
        Map<String, Integer> score = new java.util.HashMap<>();
        for (String path : findIndex) {
            int sc = fuzzy(path.toLowerCase(), q);
            if (sc >= 0) { scored.add(path); score.put(path, sc); }
        }
        scored.sort(Comparator.comparingInt((String x) -> -score.get(x)).thenComparingInt(String::length));
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < Math.min(60, scored.size()); i++) { if (i > 0) sb.append(','); sb.append(q(scored.get(i))); }
        return sb.append(']').toString();
    }

    /** Higher is better; -1 is no match. The file's name counts for more than its folders. */
    static int fuzzy(String path, String q) {
        if (q.isEmpty()) return 0;
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.equals(q)) return 1000;
        if (name.startsWith(q)) return 800;
        if (name.contains(q)) return 600;
        if (path.contains(q)) return 500;
        int inName = scattered(name, q);
        if (inName >= 0) return 300 + Math.max(0, 90 - inName);
        int inPath = scattered(path, q);
        return inPath < 0 ? -1 : Math.max(1, 200 - inPath / 4);
    }

    /** How spread out q's letters are in s (in order), or -1 when they aren't all there. */
    static int scattered(String s, String q) {
        int at = 0, gaps = 0;
        for (char c : q.toCharArray()) {
            int f = s.indexOf(c, at);
            if (f < 0) return -1;
            gaps += f - at;
            at = f + 1;
        }
        return gaps;
    }

    static String fsGrep(String query, boolean regex, boolean matchCase) throws IOException {
        if (query == null || query.isEmpty()) return "{\"hits\":[],\"truncated\":false}";
        java.util.regex.Pattern pat;
        try {
            pat = java.util.regex.Pattern.compile(regex ? query : java.util.regex.Pattern.quote(query), matchCase ? 0 : java.util.regex.Pattern.CASE_INSENSITIVE);
        } catch (java.util.regex.PatternSyntaxException bad) {
            throw new IOException("Bad pattern: " + bad.getDescription());
        }
        StringBuilder sb = new StringBuilder("{\"hits\":[");
        int hits = 0;
        boolean truncated = false;
        long deadline = System.currentTimeMillis() + 20_000;
        for (Path f : sourceFiles()) {
            if (hits >= 500 || System.currentTimeMillis() > deadline) { truncated = true; break; }
            try {
                if (Files.size(f) > (2 << 20)) continue;
                byte[] b = Files.readAllBytes(f);
                boolean binary = false;
                for (int i = 0; i < Math.min(b.length, 4096) && !binary; i++) binary = b[i] == 0;
                if (binary) continue;
                String[] lines = new String(b, StandardCharsets.UTF_8).split("\n", -1);
                for (int n = 0; n < lines.length && hits < 500; n++) {
                    var m = pat.matcher(lines[n]);
                    if (m.find()) {
                        if (hits++ > 0) sb.append(',');
                        String text = lines[n].strip();
                        sb.append("{\"path\":").append(q(relPath(f))).append(",\"line\":").append(n + 1).append(",\"text\":").append(q(text.length() > 220 ? text.substring(0, 220) : text)).append('}');
                    }
                }
            } catch (IOException unreadable) { }
        }
        return sb.append("],\"truncated\":").append(truncated).append('}').toString();
    }

    // ---- helpers -----------------------------------------------------------------------------------

    static String branch() {
        try {
            Path head = repo.resolve(".git/HEAD");
            String s = Files.readString(head).trim();
            return s.startsWith("ref: refs/heads/") ? s.substring(16) : s.substring(0, Math.min(8, s.length()));
        } catch (IOException e) { return "-"; }
    }

    static boolean portOpen(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 150);
            return true;
        } catch (IOException e) { return false; }
    }

    static List<String> netstat() {
        try {
            Process p = new ProcessBuilder("netstat", "-ano", "-p", "TCP").redirectErrorStream(true).start();
            List<String> out = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                for (String l; (l = r.readLine()) != null; ) out.add(l);
            }
            return out;
        } catch (IOException e) { return List.of(); }
    }

    static int connections(int port) {
        int n = 0;
        for (String l : netstat()) {
            String[] c = l.trim().split("\\s+");
            if (c.length >= 5 && c[1].endsWith(":" + port) && c[3].equals("ESTABLISHED")) n++;
        }
        return n;
    }

    static void stopPort(int port) throws Exception {
        for (String l : netstat()) {
            String[] c = l.trim().split("\\s+");
            if (c.length >= 5 && c[1].endsWith(":" + port) && c[3].equals("LISTENING")) {
                new ProcessBuilder("taskkill", "/T", "/F", "/PID", c[4]).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
            }
        }
    }

    static boolean processRunning(String imagePrefix) {
        return ProcessHandle.allProcesses().anyMatch(p -> p.info().command().map(c -> Path.of(c).getFileName().toString().startsWith(imagePrefix)).orElse(false));
    }

    static void deleteTree(Path d) throws IOException {
        if (!Files.exists(d)) return;
        try (var walk = Files.walk(d)) {
            for (Path p : (Iterable<Path>) walk.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
        }
    }

    static String mins(long ms) { long s = ms / 1000; return s >= 60 ? (s / 60) + "m " + (s % 60) + "s" : s + "s"; }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    interface Risky { void run() throws Exception; }

    static void startThread(String name, Risky r) {
        Thread t = new Thread(() -> {
            try { r.run(); } catch (Exception e) { if (!name.equals("job")) e.printStackTrace(); }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    static void browse(String url) throws Exception { Desktop.getDesktop().browse(new URI(url)); }
    static void browseFile(Path p) throws IOException { Desktop.getDesktop().open(p.toFile()); }

    /** An app window with no browser bars, when Edge or Chrome is around; otherwise a normal tab. */
    static void openWindow() throws Exception {
        String url = "http://127.0.0.1:" + PORT + "/";
        List<String> browsers = new ArrayList<>();
        String pf86 = System.getenv("ProgramFiles(x86)"), pf = System.getenv("ProgramFiles"), lad = System.getenv("LOCALAPPDATA");
        if (pf86 != null) browsers.add(pf86 + "\\Microsoft\\Edge\\Application\\msedge.exe");
        if (pf != null) browsers.add(pf + "\\Google\\Chrome\\Application\\chrome.exe");
        if (lad != null) browsers.add(lad + "\\Google\\Chrome\\Application\\chrome.exe");
        for (String b : browsers) {
            if (new File(b).isFile()) {
                Path profile = Path.of(lad == null ? System.getProperty("java.io.tmpdir") : lad, "OpenRune", "control-panel-window");
                new ProcessBuilder(b, "--app=" + url, "--window-size=1440,900", "--no-first-run", "--no-default-browser-check", "--user-data-dir=" + profile).start();
                return;
            }
        }
        browse(url);
    }
}
