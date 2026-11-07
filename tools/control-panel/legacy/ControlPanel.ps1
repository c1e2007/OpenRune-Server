# OpenRune control panel: one window for everything after a work session. Export map edits,
# bake custom bosses, build the cache, build the server, start/stop the server, open RSProx,
# clear the client cache, or run the whole update in one go. Every step runs with the
# low-memory settings this machine needs (one Gradle worker, small heap), and the panel stops
# the server before building so the two don't fight for memory.
#
# Launch with "OpenRune Control Panel.bat" (next to this file, and on the Desktop).

$ErrorActionPreference = 'Stop'

Add-Type -ReferencedAssemblies System.Windows.Forms, System.Drawing -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Windows.Forms;

public class ControlPanel : Form
{
    // ---- paths and settings ----------------------------------------------------------------
    const string Repo = @"C:\Users\cjeas\Desktop\OpenRune-Server";
    const string JavaHome = @"C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot";
    const string RsProxDir = @"C:\Users\cjeas\Desktop\RSProx";
    const string Cs2Bundles = "-Dopenrune.cs2.bundles=file:///C:/Users/cjeas/AppData/Roaming/openrune/cs2-local/";
    const string GradleArgs = "--max-workers=1 \"-Dorg.gradle.jvmargs=-Xmx900m\" -Pkotlin.compiler.execution.strategy=in-process --console=plain";
    const string ServerMain = "org.rsmod.server.app.GameServerKt";
    const string ServerJvm = "-XX:AutoBoxCacheMax=65535 -Xms512m -Xmx4g -XX:MinHeapFreeRatio=5 -XX:MaxHeapFreeRatio=20 -XX:+G1PeriodicGCInvokesConcurrent -XX:G1PeriodicGCInterval=15000";
    const int GamePort = 43594;
    static readonly string MapsDir = Path.Combine(Repo, @"content\areas\custom-maps\pack\src\main\resources\pack\maps");
    // map squares the editor always exports that must never go to the server (the island in progress, editor strays)
    static readonly string[] NeverExport = { "48_42", "98_200", "98_201" };
    static readonly string ClientCache = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), @".rlcustom\jagexcache\oldschool\LIVE");
    static readonly string ServerLog = Path.Combine(Repo, @"tools\control-panel\server.log");

    // ---- ui -----------------------------------------------------------------------------------
    readonly TextBox buildLog = MakeLog();
    readonly TextBox serverLog = MakeLog();
    readonly Label status = new Label();
    readonly Label serverLight = new Label();
    readonly CheckBox rescan = new CheckBox();
    readonly List<Button> actionButtons = new List<Button>();
    readonly Timer poll = new Timer();
    Process current;
    Queue<Step> pending = new Queue<Step>();
    string jobName;
    long serverLogPos;

    class Step
    {
        public string Name;
        public string Command;        // run with cmd /c in the repo, or null
        public string Exe, Args;      // or run this program directly
        public Action Action;         // or done in-process
        public Step(string name, string command) { Name = name; Command = command; }
        public Step(string name, string exe, string args) { Name = name; Exe = exe; Args = args; }
        public Step(string name, Action action) { Name = name; Action = action; }
    }

    static TextBox MakeLog()
    {
        TextBox t = new TextBox();
        t.Multiline = true; t.ReadOnly = true; t.ScrollBars = ScrollBars.Both; t.WordWrap = false;
        t.Dock = DockStyle.Fill; t.Font = new Font("Consolas", 9f);
        t.BackColor = Color.FromArgb(20, 22, 26); t.ForeColor = Color.FromArgb(205, 214, 224);
        return t;
    }

    public ControlPanel()
    {
        Text = "OpenRune Control Panel";
        Width = 1100; Height = 720; StartPosition = FormStartPosition.CenterScreen;
        BackColor = Color.FromArgb(32, 35, 41); ForeColor = Color.White; Font = new Font("Segoe UI", 9.5f);

        FlowLayoutPanel side = new FlowLayoutPanel();
        side.Dock = DockStyle.Left; side.Width = 250; side.FlowDirection = FlowDirection.TopDown; side.WrapContents = false;
        side.Padding = new Padding(10); side.AutoScroll = true;

        serverLight.AutoSize = false; serverLight.Width = 225; serverLight.Height = 28; serverLight.TextAlign = ContentAlignment.MiddleCenter;
        serverLight.Font = new Font("Segoe UI", 10f, FontStyle.Bold);
        side.Controls.Add(serverLight);

        side.Controls.Add(MakeHeader("Update without downtime"));
        side.Controls.Add(MakeButton("1. Build (server stays up)", "Export map edits and compile the server into a staging folder. The running server is not touched.", false, delegate { Run("Build while running", ExportMaps(), StageServer()); }));
        side.Controls.Add(MakeButton("2. Apply update", "Stop the server, build the cache, swap in the staged build, start the server. About a minute of downtime.", true, delegate { Run("Apply update", StopServerSteps(), BuildCache(), ApplyStaged(), StartServer()); }));

        side.Controls.Add(MakeHeader("Everything at once"));
        side.Controls.Add(MakeButton("Update everything", "Stop the server, export map edits, build the cache, build the server, start it.", false, UpdateEverything));

        side.Controls.Add(MakeHeader("Build"));
        side.Controls.Add(MakeButton("Export map edits", "Copy squares changed in the map editor into the server's map pack.", false, delegate { Run("Export map edits", ExportMaps()); }));
        side.Controls.Add(MakeButton("Create custom bosses", "Turn the boss TOMLs in content/bosses/custom-bosses into NPCs.", false, delegate { Run("Create custom bosses", new Step[] { Gradle("Create custom bosses", ":content:bosses:custom-bosses:custom-bosses-pack:createBosses") }); }));
        side.Controls.Add(MakeButton("Build cache", "Pack models, configs, maps and the world map into the game cache.", false, delegate { Run("Build cache", StopServerSteps(), BuildCache()); }));
        side.Controls.Add(MakeButton("Build server", "Compile the server code (needed after any Kotlin change).", false, delegate { Run("Build server", StopServerSteps(), BuildServer()); }));
        rescan.Text = "New module added (slower full rescan)"; rescan.AutoSize = true; rescan.ForeColor = Color.Gainsboro;
        side.Controls.Add(rescan);

        side.Controls.Add(MakeHeader("Run"));
        side.Controls.Add(MakeButton("Start server", "Start the game server (port 43594).", false, delegate { Run("Start server", StartServer()); }));
        side.Controls.Add(MakeButton("Stop server", "Stop the game server.", false, delegate { Run("Stop server", StopServerSteps()); }));
        side.Controls.Add(MakeButton("Open RSProx", "Launch RSProx to connect a client.", false, delegate { OpenRsProx(); }));

        side.Controls.Add(MakeHeader("Fixes"));
        side.Controls.Add(MakeButton("Clear client cache", "Moves the client's game cache aside so it downloads fresh (close the client first).", false, delegate { ClearClientCache(); }));
        side.Controls.Add(MakeButton("Stop Gradle daemons", "Frees memory held by background Gradle processes.", false, delegate { Run("Stop Gradle", new Step[] { Gradle("Stop Gradle daemons", "--stop") }); }));
        Button cancel = MakeButton("Cancel current job", "Stops whatever build step is running.", false, delegate { CancelJob(); });
        side.Controls.Add(cancel);
        actionButtons.Remove(cancel);

        TabControl tabs = new TabControl(); tabs.Dock = DockStyle.Fill;
        TabPage b = new TabPage("Build output"); b.Controls.Add(buildLog); tabs.TabPages.Add(b);
        TabPage s = new TabPage("Server output"); s.Controls.Add(serverLog); tabs.TabPages.Add(s);

        status.Dock = DockStyle.Bottom; status.Height = 26; status.TextAlign = ContentAlignment.MiddleLeft; status.Padding = new Padding(8, 0, 0, 0);
        status.BackColor = Color.FromArgb(24, 26, 31); status.Text = "Ready.";

        Controls.Add(tabs); Controls.Add(side); Controls.Add(status);

        poll.Interval = 1500; poll.Tick += delegate { RefreshServerState(); TailServerLog(); }; poll.Start();
        RefreshServerState();
        Log("Control panel ready. Repo: " + Repo);
    }

    Label MakeHeader(string text)
    {
        Label l = new Label(); l.Text = text.ToUpper(); l.AutoSize = false; l.Width = 225; l.Height = 26;
        l.TextAlign = ContentAlignment.BottomLeft; l.ForeColor = Color.FromArgb(140, 170, 210); l.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
        return l;
    }

    Button MakeButton(string text, string tip, bool primary, EventHandler click)
    {
        Button btn = new Button(); btn.Text = text; btn.Width = 225; btn.Height = primary ? 44 : 32;
        btn.FlatStyle = FlatStyle.Flat; btn.FlatAppearance.BorderColor = Color.FromArgb(70, 76, 88);
        btn.BackColor = primary ? Color.FromArgb(46, 110, 70) : Color.FromArgb(48, 53, 62); btn.ForeColor = Color.White;
        if (primary) btn.Font = new Font("Segoe UI", 10.5f, FontStyle.Bold);
        new ToolTip().SetToolTip(btn, tip);
        btn.Click += click;
        actionButtons.Add(btn);
        return btn;
    }

    // ---- steps --------------------------------------------------------------------------------

    Step Gradle(string name, string tasks)
    {
        return new Step(name, "call gradlew.bat " + tasks + " " + GradleArgs);
    }

    Step[] ExportMaps()
    {
        return new Step[] {
            Gradle("Export map edits", ":content:areas:custom-maps:custom-maps-pack:exportMaps"),
            new Step("Drop squares that must not be exported", delegate {
                foreach (string sq in NeverExport) {
                    string d = Path.Combine(MapsDir, sq);
                    if (Directory.Exists(d)) { Directory.Delete(d, true); LogSafe("  removed " + sq + " from the map pack"); }
                }
            })
        };
    }

    Step[] BuildCache()
    {
        return new Step[] {
            new Step("Build cache", "set \"JAVA_TOOL_OPTIONS=" + Cs2Bundles + "\" && call gradlew.bat :or-cache:mergePluginGamevals :or-cache:buildCache --no-build-cache " + GradleArgs),
            Gradle("Stop Gradle daemons", "--stop")
        };
    }

    Step[] BuildServer()
    {
        return new Step[] {
            Gradle("Build server", ":server:app:installDist" + (rescan.Checked ? " --no-configuration-cache" : "")),
            Gradle("Stop Gradle daemons", "--stop")
        };
    }

    Step[] StageServer()
    {
        return new Step[] {
            Gradle("Build server (staged)", ":server:app:stageDist" + (rescan.Checked ? " --no-configuration-cache" : "")),
            Gradle("Stop Gradle daemons", "--stop")
        };
    }

    static readonly string StagedDir = Path.Combine(Repo, "server", "app", "build", "staged", "app");
    static readonly string InstallDir = Path.Combine(Repo, "server", "app", "build", "install", "app");

    /** Replaces the install with the staged build (only while the server is stopped). */
    Step[] ApplyStaged()
    {
        Step s = new Step("Swap in the staged build", delegate {
            if (!Directory.Exists(Path.Combine(StagedDir, "lib"))) {
                LogSafe("  no staged build found; keeping the current one. (Press 1. Build first.)");
                return;
            }
            if (Directory.Exists(InstallDir)) Directory.Delete(InstallDir, true);
            CopyDir(StagedDir, InstallDir);
            LogSafe("  the staged build is now the live one.");
        });
        return new Step[] { s };
    }

    static void CopyDir(string from, string to)
    {
        Directory.CreateDirectory(to);
        foreach (string f in Directory.GetFiles(from)) File.Copy(f, Path.Combine(to, Path.GetFileName(f)), true);
        foreach (string d in Directory.GetDirectories(from)) CopyDir(d, Path.Combine(to, Path.GetFileName(d)));
    }

    Step[] StartServer()
    {
        Step s = new Step("Start server", delegate {
            if (IsServerUp()) { LogSafe("  the server is already running."); return; }
            File.WriteAllText(ServerLog, "");
            serverLogPos = 0;
            ProcessStartInfo psi = new ProcessStartInfo("cmd.exe",
                "/c \"\"" + JavaHome + "\\bin\\java.exe\" " + ServerJvm + " -cp \"server\\app\\build\\install\\app\\lib\\*\" " + ServerMain + " > \"" + ServerLog + "\" 2>&1\"");
            psi.WorkingDirectory = Repo; psi.UseShellExecute = false; psi.CreateNoWindow = true;
            psi.EnvironmentVariables["JAVA_HOME"] = JavaHome;
            Process.Start(psi);
            LogSafe("  starting... it is ready when the light turns green (about 30 seconds). Output is in the Server tab.");
        });
        return new Step[] { s };
    }

    Step[] StopServerSteps()
    {
        // find the server's java process by its main class and stop it (sent encoded, so no quoting trouble)
        string script = "$p = Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -like '*" + ServerMain + "*' }; " +
            "if ($p) { $p | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }; 'server stopped' } else { 'server was not running' }";
        string encoded = Convert.ToBase64String(Encoding.Unicode.GetBytes(script));
        return new Step[] { new Step("Stop server", "powershell.exe", "-NoProfile -NonInteractive -EncodedCommand " + encoded) };
    }

    void UpdateEverything(object sender, EventArgs e)
    {
        List<Step> all = new List<Step>();
        all.AddRange(StopServerSteps());
        all.AddRange(ExportMaps());
        all.AddRange(BuildCache());
        all.AddRange(BuildServer());
        all.AddRange(StartServer());
        Run("Update everything", all.ToArray());
    }

    void OpenRsProx()
    {
        try {
            ProcessStartInfo psi = new ProcessStartInfo(JavaHome + @"\bin\java.exe", "-jar rsprox-launcher.jar");
            psi.WorkingDirectory = RsProxDir; psi.UseShellExecute = false; psi.CreateNoWindow = true;
            Process.Start(psi);
            Log("Opening RSProx...");
        } catch (Exception ex) { Log("Could not open RSProx: " + ex.Message); }
    }

    void ClearClientCache()
    {
        if (Process.GetProcessesByName("RuneLite").Length > 0) {
            MessageBox.Show("Close the game client first, then try again.", "Client is open", MessageBoxButtons.OK, MessageBoxIcon.Information);
            return;
        }
        if (!Directory.Exists(ClientCache)) { Log("No client cache to clear (" + ClientCache + ")."); return; }
        string moved = ClientCache + ".old-" + DateTime.Now.ToString("MMdd-HHmm");
        Directory.Move(ClientCache, moved);
        Log("Client cache moved to " + moved + ". The next launch downloads it fresh. Delete the old folder when you're happy.");
    }

    // ---- runner -------------------------------------------------------------------------------

    void Run(string name, params Step[][] groups)
    {
        List<Step> all = new List<Step>();
        foreach (Step[] g in groups) all.AddRange(g);
        Run(name, all.ToArray());
    }

    void Run(string name, Step[] steps)
    {
        if (current != null || pending.Count > 0) { Log("Busy with \"" + jobName + "\". Wait for it to finish or cancel it."); return; }
        jobName = name;
        pending = new Queue<Step>(steps);
        SetBusy(true);
        Log("");
        Log("==== " + name + " ====");
        NextStep();
    }

    void NextStep()
    {
        if (pending.Count == 0) { Finish(true, null); return; }
        Step step = pending.Dequeue();
        status.Text = jobName + ": " + step.Name + "...";
        Log("-- " + step.Name);
        if (step.Action != null) {
            try { step.Action(); }
            catch (Exception ex) { Finish(false, step.Name + " failed: " + ex.Message); return; }
            NextStep();
            return;
        }
        ProcessStartInfo psi = step.Exe != null ? new ProcessStartInfo(step.Exe, step.Args) : new ProcessStartInfo("cmd.exe", "/c " + step.Command);
        psi.WorkingDirectory = Repo; psi.UseShellExecute = false; psi.CreateNoWindow = true;
        psi.RedirectStandardOutput = true; psi.RedirectStandardError = true;
        psi.EnvironmentVariables["JAVA_HOME"] = JavaHome;
        Process p = new Process(); p.StartInfo = psi; p.EnableRaisingEvents = true;
        p.OutputDataReceived += delegate(object s, DataReceivedEventArgs a) { if (a.Data != null) LogSafe(a.Data); };
        p.ErrorDataReceived += delegate(object s, DataReceivedEventArgs a) { if (a.Data != null) LogSafe(a.Data); };
        p.Exited += delegate {
            int code = p.ExitCode;
            BeginInvoke((MethodInvoker) delegate {
                current = null;
                if (code != 0) { Finish(false, step.Name + " failed (exit code " + code + "). See the output above."); return; }
                NextStep();
            });
        };
        current = p;
        p.Start(); p.BeginOutputReadLine(); p.BeginErrorReadLine();
    }

    void Finish(bool ok, string error)
    {
        pending.Clear();
        current = null;
        SetBusy(false);
        if (ok) { Log("==== " + jobName + ": done ===="); status.Text = jobName + ": done."; }
        else { Log("==== " + error + " ===="); status.Text = error; System.Media.SystemSounds.Hand.Play(); }
    }

    void CancelJob()
    {
        if (current == null && pending.Count == 0) { Log("Nothing is running."); return; }
        pending.Clear();
        if (current != null) {
            try { Process.Start(new ProcessStartInfo("taskkill", "/T /F /PID " + current.Id) { CreateNoWindow = true, UseShellExecute = false }).WaitForExit(); } catch { }
        }
        Log("Cancelled.");
    }

    void SetBusy(bool busy)
    {
        foreach (Button b in actionButtons) b.Enabled = !busy;
        UseWaitCursor = false;
    }

    // ---- logs and server state ----------------------------------------------------------------

    void Log(string line) { buildLog.AppendText(line + Environment.NewLine); }

    void LogSafe(string line)
    {
        if (InvokeRequired) BeginInvoke((MethodInvoker) delegate { Log(line); });
        else Log(line);
    }

    void TailServerLog()
    {
        try {
            if (!File.Exists(ServerLog)) return;
            using (FileStream fs = new FileStream(ServerLog, FileMode.Open, FileAccess.Read, FileShare.ReadWrite)) {
                if (fs.Length < serverLogPos) serverLogPos = 0;
                if (fs.Length == serverLogPos) return;
                fs.Seek(serverLogPos, SeekOrigin.Begin);
                byte[] buf = new byte[fs.Length - serverLogPos];
                int n = fs.Read(buf, 0, buf.Length);
                serverLogPos += n;
                serverLog.AppendText(Encoding.UTF8.GetString(buf, 0, n).Replace("\r\n", "\n").Replace("\n", Environment.NewLine));
            }
        } catch { }
    }

    static bool IsServerUp()
    {
        try {
            using (TcpClient c = new TcpClient()) {
                IAsyncResult r = c.BeginConnect("127.0.0.1", GamePort, null, null);
                bool ok = r.AsyncWaitHandle.WaitOne(300);
                if (ok) c.EndConnect(r);
                return ok && c.Connected;
            }
        } catch { return false; }
    }

    void RefreshServerState()
    {
        bool up = IsServerUp();
        serverLight.Text = up ? "SERVER ONLINE  (port " + GamePort + ")" : "SERVER OFFLINE";
        serverLight.BackColor = up ? Color.FromArgb(40, 130, 70) : Color.FromArgb(130, 45, 45);
    }

    [STAThread]
    public static void Start()
    {
        Application.EnableVisualStyles();
        Application.Run(new ControlPanel());
    }
}
'@

if ($args -contains '-check') { 'compiled ok'; return }
[ControlPanel]::Start()
