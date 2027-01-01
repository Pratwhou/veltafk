using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace VeltLauncherPc
{
    internal static class Program
    {
#if OWNER_EDITION
        private const string AppVersion = "2.0.5-owner";
        private const bool IsOwnerEdition = true;
#else
        private const string AppVersion = "2.0.5";
        private const bool IsOwnerEdition = false;
#endif
        private const string NodeVersion = "v22.14.0";
        private const string NodeZipUrl = "https://nodejs.org/dist/v22.14.0/node-v22.14.0-win-x64.zip";
        private const int ServerPort = 3000;

        [STAThread]
        private static void Main()
        {
            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12 | (SecurityProtocolType)3072;
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new LauncherContext());
        }

        internal sealed class LauncherContext : ApplicationContext
        {
            private readonly SplashForm _splash;
            private readonly NotifyIcon _tray;
            private Process _serverProc;
            private readonly string _baseDir;
            private readonly string _appDir;
            private readonly string _runtimeDir;

            public LauncherContext()
            {
                _baseDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "VeltLauncher"
                );
                _appDir = Path.Combine(_baseDir, "app");
                _runtimeDir = Path.Combine(_baseDir, "runtime");

                _splash = new SplashForm();
                _splash.Show();

                var menu = new ContextMenuStrip();
                menu.Items.Add("Open VeltLauncher", null, (s, e) => OpenAppWindow());
                menu.Items.Add(new ToolStripSeparator());
                menu.Items.Add("Quit VeltLauncher", null, (s, e) => ShutdownAll());

                _tray = new NotifyIcon
                {
                    Text = IsOwnerEdition ? "VeltLauncher PC v2.0.5 (Owner)" : "VeltLauncher PC v2.0.5",
                    Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath) ?? SystemIcons.Application,
                    ContextMenuStrip = menu,
                    Visible = true
                };
                _tray.DoubleClick += (s, e) => OpenAppWindow();

                Task.Run(() => BootstrapAndLaunch());
            }

            private void SetStatus(string text, int percent)
            {
                if (_splash.IsDisposed) return;
                try
                {
                    _splash.BeginInvoke((Action)(() => _splash.UpdateProgress(text, percent)));
                }
                catch { }
            }

            private void BootstrapAndLaunch()
            {
                try
                {
                    Directory.CreateDirectory(_baseDir);
                    Directory.CreateDirectory(_appDir);

                    // 1. If already running on port 3000, just pop open the app window immediately!
                    if (IsServerHealthy())
                    {
                        SetStatus("VeltLauncher is already running — opening window...", 100);
                        OpenAppWindow();
                        HideSplashAndNotify("VeltLauncher is already running in the tray.");
                        return;
                    }

                    // 2. Extract embedded PC app payload if first run or version updated
                    SetStatus("Preparing VeltLauncher v" + AppVersion + "...", 12);
                    ExtractPayloadIfNeeded();

                    // 3. Locate system Node.js or auto-download portable Node.js LTS (zero admin required)
                    string nodeExe = FindNodeExecutable();
                    if (string.IsNullOrEmpty(nodeExe))
                    {
                        SetStatus("Downloading portable Node.js runtime (one-time setup)...", 25);
                        nodeExe = DownloadPortableNode();
                    }

                    string nodeDir = Path.GetDirectoryName(nodeExe);
                    string npmCmd = Path.Combine(nodeDir, "npm.cmd");
                    if (!File.Exists(npmCmd)) npmCmd = "npm.cmd";

                    // 4. First-time npm install if node_modules is missing
                    string modulesDir = Path.Combine(_appDir, "node_modules");
                    if (!Directory.Exists(modulesDir) || !Directory.Exists(Path.Combine(modulesDir, "express")))
                    {
                        SetStatus("Installing Minecraft Java & Bedrock engines (first run only)...", 55);
                        RunHiddenProcess(npmCmd, "install --omit=dev --no-audit --no-fund", _appDir, nodeDir);
                    }

                    // 5. Launch local VeltLauncher engine
                    SetStatus("Starting VeltLauncher engine...", 82);
                    StartNodeServer(nodeExe, nodeDir);

                    bool ready = WaitForServer(25000);
                    if (!ready)
                    {
                        throw new Exception("VeltLauncher engine did not respond on http://127.0.0.1:" + ServerPort + ". Check antivirus/firewall settings and retry.");
                    }

                    SetStatus("Launching VeltLauncher...", 100);
                    OpenAppWindow();
                    HideSplashAndNotify("VeltLauncher PC is running. Right-click the tray icon anytime to reopen or quit.");
                }
                catch (Exception ex)
                {
                    try
                    {
                        _splash.BeginInvoke((Action)(() =>
                        {
                            _splash.Close();
                            MessageBox.Show(
                                "VeltLauncher could not start:\n\n" + ex.Message,
                                "VeltLauncher PC",
                                MessageBoxButtons.OK,
                                MessageBoxIcon.Error
                            );
                            ShutdownAll();
                        }));
                    }
                    catch
                    {
                        ShutdownAll();
                    }
                }
            }

            private void ExtractPayloadIfNeeded()
            {
                string versionFile = Path.Combine(_appDir, ".velt_version");
                string existing = File.Exists(versionFile) ? File.ReadAllText(versionFile).Trim() : "";
                string serverJs = Path.Combine(_appDir, "src", "server.js");
                if (existing == AppVersion && File.Exists(serverJs)) return;

                Assembly asm = Assembly.GetExecutingAssembly();
                using (Stream stream = asm.GetManifestResourceStream("VeltLauncher.payload.zip"))
                {
                    if (stream == null) throw new Exception("Embedded VeltLauncher app payload is missing.");
                    using (var archive = new ZipArchive(stream, ZipArchiveMode.Read))
                    {
                        foreach (ZipArchiveEntry entry in archive.Entries)
                        {
                            if (string.IsNullOrEmpty(entry.Name)) continue;
                            string destPath = Path.Combine(_appDir, entry.FullName.Replace('/', Path.DirectorySeparatorChar));
                            string destDir = Path.GetDirectoryName(destPath);
                            if (!string.IsNullOrEmpty(destDir)) Directory.CreateDirectory(destDir);
                            entry.ExtractToFile(destPath, true);
                        }
                    }
                }
                File.WriteAllText(versionFile, AppVersion);
            }

            private string FindNodeExecutable()
            {
                // Prefer portable runtime if previously downloaded
                string portableNode = Path.Combine(_runtimeDir, "node-" + NodeVersion + "-win-x64", "node.exe");
                if (File.Exists(portableNode)) return portableNode;

                // Check standard install locations
                string[] candidates = new[]
                {
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "nodejs", "node.exe"),
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "nodejs", "node.exe")
                };
                foreach (string c in candidates)
                {
                    if (File.Exists(c)) return c;
                }

                // Check PATH
                try
                {
                    var psi = new ProcessStartInfo("where.exe", "node.exe")
                    {
                        UseShellExecute = false,
                        RedirectStandardOutput = true,
                        CreateNoWindow = true
                    };
                    using (var p = Process.Start(psi))
                    {
                        string output = p.StandardOutput.ReadToEnd();
                        p.WaitForExit(3000);
                        foreach (string line in output.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
                        {
                            string t = line.Trim();
                            if (File.Exists(t)) return t;
                        }
                    }
                }
                catch { }

                return null;
            }

            private string DownloadPortableNode()
            {
                Directory.CreateDirectory(_runtimeDir);
                string zipPath = Path.Combine(_runtimeDir, "node.zip");
                string targetExe = Path.Combine(_runtimeDir, "node-" + NodeVersion + "-win-x64", "node.exe");
                if (File.Exists(targetExe)) return targetExe;

                using (var wc = new WebClient())
                {
                    wc.DownloadProgressChanged += (s, e) =>
                    {
                        int mapped = 25 + (int)(e.ProgressPercentage * 0.22);
                        SetStatus("Downloading portable Node.js runtime (" + e.ProgressPercentage + "%)...", mapped);
                    };
                    var done = new ManualResetEventSlim(false);
                    Exception dlErr = null;
                    wc.DownloadFileCompleted += (s, e) =>
                    {
                        dlErr = e.Error;
                        done.Set();
                    };
                    wc.DownloadFileAsync(new Uri(NodeZipUrl), zipPath);
                    done.Wait();
                    if (dlErr != null) throw new Exception("Could not download Node.js runtime: " + dlErr.Message);
                }

                SetStatus("Extracting Node.js runtime...", 48);
                ZipFile.ExtractToDirectory(zipPath, _runtimeDir);
                try { File.Delete(zipPath); } catch { }

                if (!File.Exists(targetExe))
                {
                    throw new Exception("Portable Node.js extraction failed.");
                }
                return targetExe;
            }

            private void RunHiddenProcess(string fileName, string args, string workDir, string prependPath)
            {
                var psi = new ProcessStartInfo(fileName, args)
                {
                    WorkingDirectory = workDir,
                    UseShellExecute = false,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    CreateNoWindow = true
                };
                string curPath = Environment.GetEnvironmentVariable("PATH") ?? "";
                if (!string.IsNullOrEmpty(prependPath))
                {
                    psi.EnvironmentVariables["PATH"] = prependPath + ";" + curPath;
                }

                using (var proc = Process.Start(psi))
                {
                    string stderr = proc.StandardError.ReadToEnd();
                    proc.WaitForExit();
                    if (proc.ExitCode != 0)
                    {
                        throw new Exception("Setup step failed (exit " + proc.ExitCode + "):\n" + stderr);
                    }
                }
            }

            private void StartNodeServer(string nodeExe, string nodeDir)
            {
                var psi = new ProcessStartInfo(nodeExe, "src/server.js")
                {
                    WorkingDirectory = _appDir,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                psi.EnvironmentVariables["PORT"] = ServerPort.ToString();
                if (IsOwnerEdition)
                {
                    psi.EnvironmentVariables["VELT_OWNER_EDITION"] = "1";
                }
                string curPath = Environment.GetEnvironmentVariable("PATH") ?? "";
                if (!string.IsNullOrEmpty(nodeDir))
                {
                    psi.EnvironmentVariables["PATH"] = nodeDir + ";" + curPath;
                }
                _serverProc = Process.Start(psi);
            }

            private bool IsServerHealthy()
            {
                try
                {
                    var req = (HttpWebRequest)WebRequest.Create("http://127.0.0.1:" + ServerPort + "/");
                    req.Timeout = 1200;
                    using (var resp = (HttpWebResponse)req.GetResponse())
                    {
                        return (int)resp.StatusCode >= 200 && (int)resp.StatusCode < 400;
                    }
                }
                catch
                {
                    return false;
                }
            }

            private bool WaitForServer(int timeoutMs)
            {
                var sw = Stopwatch.StartNew();
                while (sw.ElapsedMilliseconds < timeoutMs)
                {
                    if (_serverProc != null && _serverProc.HasExited) return false;
                    if (IsServerHealthy()) return true;
                    Thread.Sleep(350);
                }
                return false;
            }

            private void OpenAppWindow()
            {
                string url = "http://127.0.0.1:" + ServerPort;
                string[] browsers = new[]
                {
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "Microsoft", "Edge", "Application", "msedge.exe"),
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Microsoft", "Edge", "Application", "msedge.exe"),
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Google", "Chrome", "Application", "chrome.exe"),
                    Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "Google", "Chrome", "Application", "chrome.exe")
                };

                foreach (string b in browsers)
                {
                    if (File.Exists(b))
                    {
                        try
                        {
                            Process.Start(new ProcessStartInfo(b, "--app=" + url + " --window-size=1360,840")
                            {
                                UseShellExecute = false
                            });
                            return;
                        }
                        catch { }
                    }
                }

                // Fallback to default browser
                try
                {
                    Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
                }
                catch { }
            }

            private void HideSplashAndNotify(string tip)
            {
                try
                {
                    _splash.BeginInvoke((Action)(() =>
                    {
                        _splash.Hide();
                        _tray.ShowBalloonTip(2500, "VeltLauncher PC", tip, ToolTipIcon.Info);
                    }));
                }
                catch { }
            }

            private void ShutdownAll()
            {
                try
                {
                    if (_serverProc != null && !_serverProc.HasExited)
                    {
                        _serverProc.Kill();
                    }
                }
                catch { }
                try { _tray.Visible = false; _tray.Dispose(); } catch { }
                try { if (!_splash.IsDisposed) _splash.Close(); } catch { }
                ExitThread();
            }
        }

        internal sealed class SplashForm : Form
        {
            private readonly Label _statusLabel;
            private readonly Panel _barFill;
            private readonly Panel _barTrack;

            public SplashForm()
            {
                FormBorderStyle = FormBorderStyle.None;
                StartPosition = FormStartPosition.CenterScreen;
                Size = new Size(420, 210);
                BackColor = ColorTranslator.FromHtml("#141619");
                TopMost = true;
                DoubleBuffered = true;

                Paint += (s, e) =>
                {
                    var g = e.Graphics;
                    g.SmoothingMode = SmoothingMode.AntiAlias;
                    using (var pen = new Pen(ColorTranslator.FromHtml("#3A414F"), 1.5f))
                    {
                        g.DrawRectangle(pen, 1, 1, Width - 3, Height - 3);
                    }

                    // Draw redesigned VeltLauncher VL Emerald Crest at (28, 32, size 56)
                    float ox = 28f, oy = 32f, sc = 56f / 108f;
                    Func<float, float, PointF> Pt = (x, y) => new PointF(ox + x * sc, oy + y * sc);

                    using (var bgB = new SolidBrush(ColorTranslator.FromHtml("#1E2228")))
                    using (var borderP = new Pen(ColorTranslator.FromHtml("#3A414F"), 1.2f))
                    {
                        g.FillRectangle(bgB, ox, oy, 56, 56);
                        g.DrawRectangle(borderP, ox, oy, 56, 56);
                    }
                    using (var fgB = new SolidBrush(ColorTranslator.FromHtml("#F3F3EE")))
                    using (var emB = new SolidBrush(ColorTranslator.FromHtml("#47B840")))
                    using (var mintB = new SolidBrush(ColorTranslator.FromHtml("#66D45E")))
                    using (var goldB = new SolidBrush(ColorTranslator.FromHtml("#E8B339")))
                    {
                        g.FillPolygon(emB, new[] { Pt(26, 10), Pt(82, 10), Pt(77, 15), Pt(31, 15) });
                        g.FillPolygon(fgB, new[] {
                            Pt(26,33), Pt(37.5f,33), Pt(53,69), Pt(68.5f,33), Pt(80,33),
                            Pt(62.8f,72.5f), Pt(80,72.5f), Pt(76.5f,81), Pt(47.5f,81)
                        });
                        g.FillPolygon(emB, new[] {
                            Pt(53,19.5f), Pt(65.5f,34.5f), Pt(58.8f,34.5f),
                            Pt(53,27.6f), Pt(47.2f,34.5f), Pt(40.5f,34.5f)
                        });
                        g.FillPolygon(mintB, new[] {
                            Pt(53,19.5f), Pt(65.5f,34.5f), Pt(62.2f,34.5f),
                            Pt(53,23.5f), Pt(43.8f,34.5f), Pt(40.5f,34.5f)
                        });
                        g.FillPolygon(emB, new[] {
                            Pt(53,38), Pt(58.5f,44.5f), Pt(53,51), Pt(47.5f,44.5f)
                        });
                        g.FillPolygon(goldB, new[] {
                            Pt(53,16), Pt(55.4f,19), Pt(53,22), Pt(50.6f,19)
                        });
                    }
                };

                var title = new Label
                {
                    Text = "VeltLauncher",
                    ForeColor = ColorTranslator.FromHtml("#F3F3EE"),
                    Font = new Font("Segoe UI", 18f, FontStyle.Bold),
                    Location = new Point(98, 32),
                    AutoSize = true
                };
                var sub = new Label
                {
                    Text = "PC Edition · v" + AppVersion + " (Java + Bedrock)",
                    ForeColor = ColorTranslator.FromHtml("#47B840"),
                    Font = new Font("Segoe UI", 9.5f, FontStyle.Regular),
                    Location = new Point(100, 66),
                    AutoSize = true
                };

                _statusLabel = new Label
                {
                    Text = "Starting VeltLauncher...",
                    ForeColor = ColorTranslator.FromHtml("#B0B6C0"),
                    Font = new Font("Segoe UI", 9.5f, FontStyle.Regular),
                    Location = new Point(28, 126),
                    Size = new Size(364, 22)
                };

                _barTrack = new Panel
                {
                    BackColor = ColorTranslator.FromHtml("#282D36"),
                    Location = new Point(28, 156),
                    Size = new Size(364, 8)
                };
                _barFill = new Panel
                {
                    BackColor = ColorTranslator.FromHtml("#47B840"),
                    Location = new Point(0, 0),
                    Size = new Size(36, 8)
                };
                _barTrack.Controls.Add(_barFill);

                Controls.Add(title);
                Controls.Add(sub);
                Controls.Add(_statusLabel);
                Controls.Add(_barTrack);
            }

            public void UpdateProgress(string status, int percent)
            {
                _statusLabel.Text = status;
                int clamped = Math.Max(5, Math.Min(100, percent));
                _barFill.Width = (int)(_barTrack.Width * (clamped / 100.0));
            }
        }
    }
}
