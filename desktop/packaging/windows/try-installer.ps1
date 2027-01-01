# Installs the present installer for this user, opens the app, brings its window to full screen and back with pictures of
# the screen, and removes it again. It never connects. Made for a machine that is thrown away afterwards.
param([string]$Out = 'shots')
$ErrorActionPreference = 'Stop'
$desktop = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
New-Item -ItemType Directory -Force $Out | Out-Null
$Out = (Resolve-Path $Out).Path

Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Native {
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr window, int how);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
    [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
}
'@
[void][Native]::SetProcessDPIAware()
try { Set-DisplayResolution -Width 1920 -Height 1080 -Force } catch { Write-Host "The screen keeps its size: $($_.Exception.Message)" }
Start-Sleep 2

# In the dark look a wrong colour between two pictures cannot be missed.
Set-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize' AppsUseLightTheme 0 -Type DWord

function Save-Screen([string]$Name) {
    $area = [Windows.Forms.SystemInformation]::VirtualScreen
    $picture = New-Object Drawing.Bitmap $area.Width, $area.Height
    $graphics = [Drawing.Graphics]::FromImage($picture)
    $graphics.CopyFromScreen($area.Location, [Drawing.Point]::Empty, $area.Size)
    $graphics.Dispose()
    return @{ Name = $Name; Picture = $picture }
}

function Save-Film([string]$Name, [int]$Window, [int]$How) {
    $film = @()
    $watch = [Diagnostics.Stopwatch]::StartNew()
    [void][Native]::ShowWindow([IntPtr]$Window, $How)
    while ($watch.ElapsedMilliseconds -lt 2600) { $film += Save-Screen ('{0}-{1:0000}' -f $Name, $watch.ElapsedMilliseconds) }
    Start-Sleep 1
    $film += Save-Screen "$Name-end"
    foreach ($one in $film) { $one.Picture.Save((Join-Path $Out "$($one.Name).png"), [Drawing.Imaging.ImageFormat]::Png); $one.Picture.Dispose() }
}

$msi = Get-ChildItem (Join-Path $desktop 'build\windows\*.msi') | Select-Object -First 1
$run = Start-Process msiexec.exe -ArgumentList '/i', "`"$($msi.FullName)`"", '/qn', '/l*v', "`"$Out\install.log`"" -Wait -PassThru
if ($run.ExitCode) { throw "The installer ended with $($run.ExitCode)" }
$exe = Join-Path $env:LOCALAPPDATA 'Programs\AmyraxVPN\AmyraxVPN.exe'
if (-not (Test-Path -LiteralPath $exe)) { throw "$exe was not installed" }

try {
    $app = Get-Process AmyraxVPN -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $app) { $app = Start-Process $exe -PassThru }
    $window = 0
    foreach ($second in 1..60) {
        Start-Sleep 1
        $window = [int](Get-Process AmyraxVPN -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1).MainWindowHandle
        if ($window) { break }
    }
    if (-not $window) { throw 'The app shows no window' }
    Write-Host "A window after $second seconds"
    Start-Sleep 8
    [void][Native]::SetForegroundWindow([IntPtr]$window)
    $first = Save-Screen 'open'
    $first.Picture.Save((Join-Path $Out 'open.png'))
    Save-Film 'full' $window 3
    Save-Film 'back' $window 9
    if (-not (Get-Process AmyraxVPN -ErrorAction SilentlyContinue)) { throw 'The app has ended by itself' }
} finally {
    Get-ChildItem (Join-Path $env:LOCALAPPDATA 'AmyraxVPN') -Recurse -Filter '*.log' -ErrorAction SilentlyContinue | Copy-Item -Destination $Out
    Get-Process AmyraxVPN, amyrax-* -ErrorAction SilentlyContinue | Stop-Process -Force
    Start-Sleep 2
    $run = Start-Process msiexec.exe -ArgumentList '/x', "`"$($msi.FullName)`"", '/qn' -Wait -PassThru
    Write-Host "Removed ($($run.ExitCode)), left behind: $(Test-Path -LiteralPath $exe)"
}
