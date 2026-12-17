// ThinkClear.exe：用同一個資料夾裡附帶的 Java（runtime\）開啟 app\ThinkClear.jar。
// 這樣別台電腦不用先安裝 Java，雙擊就能用。由 build-exe.ps1 用 Windows 內建的 csc.exe 編譯。
using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Windows.Forms;

static class Launcher
{
    [STAThread]
    static int Main(string[] args)
    {
        string dir = AppDomain.CurrentDomain.BaseDirectory;
        string jar = Path.Combine(dir, "app", "ThinkClear.jar");
        string javaw = Path.Combine(dir, "runtime", "bin", "javaw.exe");

        if (!File.Exists(jar))
        {
            MessageBox.Show("找不到 app\\ThinkClear.jar。\n請把整個 ThinkClear 資料夾一起複製，不要只複製 ThinkClear.exe。",
                "思緒釐清器", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
        if (!File.Exists(javaw))
        {
            javaw = "javaw"; // 沒有附帶 Java 時，改用電腦上安裝的
        }

        var cmd = new StringBuilder("-jar ").Append(Quote(jar));
        foreach (string a in args)
        {
            cmd.Append(' ').Append(Quote(a));
        }
        try
        {
            var info = new ProcessStartInfo(javaw, cmd.ToString());
            info.UseShellExecute = false;
            info.WorkingDirectory = dir;
            Process.Start(info);
            return 0;
        }
        catch (Exception e)
        {
            MessageBox.Show("無法啟動 Java：" + e.Message + "\n請把整個 ThinkClear 資料夾一起複製（裡面的 runtime 資料夾就是 Java）。",
                "思緒釐清器", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    static string Quote(string s)
    {
        return "\"" + s.Replace("\"", "\\\"") + "\"";
    }
}
