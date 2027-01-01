using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Win32;

namespace VeltLauncherSetup
{
    internal static class Program
    {
        private const string AppName = "VeltLauncher";
        private const string AppVersion = "2.0.5";
        private const string Publisher = "VeltLauncher (Pratwhou)";
        private const string UninstallRegKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\VeltLauncher";

        [STAThread]
        static void Main(string[] args)
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);

            if (args != null && args.Length > 0 && args[0].Equals("/uninstall", StringComparison.OrdinalIgnoreCase))
            {
                RunUninstall();
                return;
            }

            Application.Run(new SetupForm());
        }

        internal static string InstallDir
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), AppName); }
        }

        internal static string InstalledExe
        {
            get { return Path.Combine(InstallDir, "VeltLauncher.exe"); }
        }

        internal static string InstalledUninstaller
        {
            get { return Path.Combine(InstallDir, "VeltLauncher-Setup.exe"); }
        }

        internal static string DesktopShortcut
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), "VeltLauncher.lnk"); }
        }

        internal static string StartMenuShortcut
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), "VeltLauncher.lnk"); }
        }

        internal static void CreateShortcut(string shortcutPath, string targetPath, string description)
        {
            try
            {
                Type shellType = Type.GetTypeFromProgID("WScript.Shell");
                if (shellType == null) return;
                dynamic shell = Activator.CreateInstance(shellType);
                dynamic sc = shell.CreateShortcut(shortcutPath);
                sc.TargetPath = targetPath;
                sc.WorkingDirectory = Path.GetDirectoryName(targetPath);
                sc.Description = description;
                sc.IconLocation = targetPath + ",0";
                sc.Save();
            }
            catch { }
        }

        internal static void RegisterUninstall()
        {
            try
            {
                using (var key = Registry.CurrentUser.CreateSubKey(UninstallRegKey))
                {
                    if (key == null) return;
                    key.SetValue("DisplayName", AppName);
                    key.SetValue("DisplayVersion", AppVersion);
                    key.SetValue("Publisher", Publisher);
                    key.SetValue("InstallLocation", InstallDir);
                    key.SetValue("DisplayIcon", InstalledExe);
                    key.SetValue("UninstallString", "\"" + InstalledUninstaller + "\" /uninstall");
                    key.SetValue("NoModify", 1, RegistryValueKind.DWord);
                    key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
                }
            }
            catch { }
        }

        private static void RunUninstall()
        {
            var confirm = MessageBox.Show(
                "Uninstall VeltLauncher from your PC?\n\nYour license key and Discord account are unaffected.",
                "Uninstall VeltLauncher",
                MessageBoxButtons.YesNo,
                MessageBoxIcon.Question
            );
            if (confirm != DialogResult.Yes) return;

            try { if (File.Exists(DesktopShortcut)) File.Delete(DesktopShortcut); } catch { }
            try { if (File.Exists(StartMenuShortcut)) File.Delete(StartMenuShortcut); } catch { }
            try { Registry.CurrentUser.DeleteSubKeyTree(UninstallRegKey, false); } catch { }
            try { if (File.Exists(InstalledExe)) File.Delete(InstalledExe); } catch { }

            MessageBox.Show("VeltLauncher has been uninstalled.", "Uninstall Complete", MessageBoxButtons.OK, MessageBoxIcon.Information);
        }

        internal static void ExtractPayload(string destPath)
        {
            var asm = Assembly.GetExecutingAssembly();
            using (var stream = asm.GetManifestResourceStream("VeltLauncher.exe"))
            {
                if (stream == null) throw new InvalidOperationException("Embedded VeltLauncher.exe payload not found.");
                using (var fs = new FileStream(destPath, FileMode.Create, FileAccess.Write, FileShare.None))
                {
                    stream.CopyTo(fs);
                }
            }
        }
    }

    internal sealed class SetupForm : Form
    {
        private readonly CheckBox chkDesktop;
        private readonly CheckBox chkStartMenu;
        private readonly CheckBox chkLaunch;
        private readonly ProgressBar progress;
        private readonly Label lblStatus;
        private readonly Button btnInstall;
        private readonly Button btnCancel;

        public SetupForm()
        {
            Text = "VeltLauncher Setup — v2.0.5";
            Size = new Size(540, 390);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Color.FromArgb(11, 13, 19);
            ForeColor = Color.FromArgb(244, 246, 250);
            Font = new Font("Segoe UI", 9.5f);
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }

            var accentBar = new Panel
            {
                Dock = DockStyle.Top,
                Height = 4,
                BackColor = Color.FromArgb(129, 140, 248)
            };
            Controls.Add(accentBar);

            var lblTitle = new Label
            {
                Text = "Install VeltLauncher",
                Font = new Font("Segoe UI", 18f, FontStyle.Bold),
                ForeColor = Color.White,
                Location = new Point(28, 26),
                AutoSize = true
            };
            Controls.Add(lblTitle);

            var lblSub = new Label
            {
                Text = "24/7 Java & Bedrock Minecraft AFK Client for Windows (v2.0.5)",
                ForeColor = Color.FromArgb(155, 163, 181),
                Location = new Point(30, 62),
                Size = new Size(470, 22)
            };
            Controls.Add(lblSub);

            var pathBox = new Label
            {
                Text = "Install folder:  " + Program.InstallDir,
                BackColor = Color.FromArgb(23, 26, 35),
                ForeColor = Color.FromArgb(190, 200, 220),
                Font = new Font("Consolas", 8.5f),
                Location = new Point(30, 96),
                Size = new Size(466, 30),
                TextAlign = ContentAlignment.MiddleLeft,
                Padding = new Padding(10, 0, 0, 0)
            };
            Controls.Add(pathBox);

            chkDesktop = new CheckBox
            {
                Text = "Create Desktop shortcut",
                Checked = true,
                ForeColor = Color.FromArgb(230, 234, 244),
                Location = new Point(32, 142),
                AutoSize = true
            };
            chkStartMenu = new CheckBox
            {
                Text = "Add to Windows Start Menu & Installed Apps",
                Checked = true,
                ForeColor = Color.FromArgb(230, 234, 244),
                Location = new Point(32, 170),
                AutoSize = true
            };
            chkLaunch = new CheckBox
            {
                Text = "Launch VeltLauncher after installation",
                Checked = true,
                ForeColor = Color.FromArgb(230, 234, 244),
                Location = new Point(32, 198),
                AutoSize = true
            };
            Controls.Add(chkDesktop);
            Controls.Add(chkStartMenu);
            Controls.Add(chkLaunch);

            progress = new ProgressBar
            {
                Location = new Point(30, 242),
                Size = new Size(466, 18),
                Minimum = 0,
                Maximum = 100,
                Value = 0
            };
            Controls.Add(progress);

            lblStatus = new Label
            {
                Text = "Ready to install. No administrator rights required.",
                ForeColor = Color.FromArgb(130, 142, 165),
                Location = new Point(30, 266),
                Size = new Size(466, 22)
            };
            Controls.Add(lblStatus);

            btnCancel = new Button
            {
                Text = "Cancel",
                Location = new Point(282, 302),
                Size = new Size(96, 34),
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(23, 26, 35),
                ForeColor = Color.FromArgb(180, 190, 205)
            };
            btnCancel.FlatAppearance.BorderColor = Color.FromArgb(46, 52, 70);
            btnCancel.Click += (s, e) => Close();
            Controls.Add(btnCancel);

            btnInstall = new Button
            {
                Text = "Install Now",
                Location = new Point(386, 302),
                Size = new Size(110, 34),
                FlatStyle = FlatStyle.Flat,
                BackColor = Color.FromArgb(129, 140, 248),
                ForeColor = Color.FromArgb(7, 8, 11),
                Font = new Font("Segoe UI", 9.5f, FontStyle.Bold)
            };
            btnInstall.FlatAppearance.BorderSize = 0;
            btnInstall.Click += async (s, e) => await RunInstallAsync();
            Controls.Add(btnInstall);
        }

        private async Task RunInstallAsync()
        {
            btnInstall.Enabled = false;
            btnCancel.Enabled = false;
            chkDesktop.Enabled = false;
            chkStartMenu.Enabled = false;
            chkLaunch.Enabled = false;

            try
            {
                lblStatus.Text = "Creating installation folder...";
                progress.Value = 20;
                await Task.Delay(180);

                Directory.CreateDirectory(Program.InstallDir);

                lblStatus.Text = "Installing VeltLauncher.exe...";
                progress.Value = 50;
                await Task.Run(() =>
                {
                    Program.ExtractPayload(Program.InstalledExe);
                    try
                    {
                        if (!string.Equals(Application.ExecutablePath, Program.InstalledUninstaller, StringComparison.OrdinalIgnoreCase))
                            File.Copy(Application.ExecutablePath, Program.InstalledUninstaller, true);
                    }
                    catch { }
                });

                lblStatus.Text = "Creating Windows shortcuts & registering app...";
                progress.Value = 80;
                await Task.Delay(180);

                if (chkDesktop.Checked)
                    Program.CreateShortcut(Program.DesktopShortcut, Program.InstalledExe, "VeltLauncher — 24/7 Minecraft AFK Client");
                if (chkStartMenu.Checked)
                    Program.CreateShortcut(Program.StartMenuShortcut, Program.InstalledExe, "VeltLauncher — 24/7 Minecraft AFK Client");
                Program.RegisterUninstall();

                progress.Value = 100;
                lblStatus.ForeColor = Color.FromArgb(34, 211, 160);
                lblStatus.Text = "VeltLauncher v2.0.5 installed successfully!";
                await Task.Delay(350);

                if (chkLaunch.Checked)
                {
                    Process.Start(new ProcessStartInfo
                    {
                        FileName = Program.InstalledExe,
                        WorkingDirectory = Program.InstallDir,
                        UseShellExecute = true
                    });
                }
                Close();
            }
            catch (Exception ex)
            {
                lblStatus.ForeColor = Color.FromArgb(244, 63, 94);
                lblStatus.Text = "Install failed: " + ex.Message;
                btnInstall.Enabled = true;
                btnCancel.Enabled = true;
            }
        }
    }
}
