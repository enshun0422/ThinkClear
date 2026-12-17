# 產生可攜版：dist\ThinkClear\ThinkClear.exe（附帶 Java，別台電腦不用安裝 Java）
# 用法（在專案資料夾）：powershell -ExecutionPolicy Bypass -File packaging\build-exe.ps1
# 可以用 -Jdk 指定 JDK 資料夾（要有 bin\javac.exe 與 bin\jar.exe）；沒指定就找 Eclipse 附帶的 Java。
param([string]$Jdk = "")
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not $Jdk) {
    $found = Get-ChildItem "$env:USERPROFILE\.p2\pool\plugins" -Directory -Filter "org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_*" -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if (-not $found) { throw "找不到 JDK，請用 -Jdk 指定（例如 -Jdk 'C:\Program Files\Java\jdk-25'）" }
    $Jdk = Join-Path $found.FullName "jre"
}
$bin = Join-Path $Jdk "bin"
foreach ($t in "javac.exe", "jar.exe", "javaw.exe") {
    if (-not (Test-Path (Join-Path $bin $t))) { throw "$Jdk 裡沒有 bin\$t" }
}
$csc = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if (-not (Test-Path $csc)) { throw "找不到 Windows 內建的 C# 編譯器：$csc" }

$out = Join-Path $root "dist\ThinkClear"
$build = Join-Path $root "dist\build"
Remove-Item (Join-Path $root "dist") -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$out\app", $build | Out-Null

Write-Host "1/4 編譯 Java"
$sources = @("src\module-info.java") + (Get-ChildItem "src\thinkclear\*.java" | ForEach-Object { $_.FullName })
& "$bin\javac.exe" -encoding UTF-8 -d "$build\classes" @sources
if ($LASTEXITCODE -ne 0) { throw "javac 失敗" }

Write-Host "2/4 打包 ThinkClear.jar"
& "$bin\jar.exe" --create --file "$out\app\ThinkClear.jar" --main-class thinkclear.App -C "$build\classes" .
if ($LASTEXITCODE -ne 0) { throw "jar 失敗" }

Write-Host "3/4 編譯 ThinkClear.exe"
& $csc /nologo /target:winexe /codepage:65001 /optimize+ "/out:$out\ThinkClear.exe" /r:System.Windows.Forms.dll "packaging\Launcher.cs"
if ($LASTEXITCODE -ne 0) { throw "csc 失敗" }

Write-Host "4/4 複製 Java 執行環境"
# 原始碼（src.zip）與編譯器的符號表（ct.sym）執行時用不到，不複製
robocopy $Jdk "$out\runtime" /E /NFL /NDL /NJH /NJS /NP /XF src.zip ct.sym | Out-Null
if ($LASTEXITCODE -ge 8) { throw "robocopy 失敗（$LASTEXITCODE）" }
Copy-Item "使用說明.md" $out

Remove-Item $build -Recurse -Force
Compress-Archive -Path $out -DestinationPath (Join-Path $root "dist\ThinkClear-windows.zip") -Force
$mb = [math]::Round((Get-ChildItem $out -Recurse | Measure-Object Length -Sum).Sum / 1MB)
Write-Host "完成：dist\ThinkClear\ThinkClear.exe（整個資料夾約 $mb MB），壓縮檔 dist\ThinkClear-windows.zip"
exit 0
