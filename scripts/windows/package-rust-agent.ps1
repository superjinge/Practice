param(
  [string]$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path,
  [string]$OutputDir = "",
  [string]$SumatraExe = ""
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($OutputDir)) {
  $OutputDir = Join-Path $ProjectRoot "dist\rust-agent-win"
}

$rustRoot = Join-Path $ProjectRoot "print-agent-tauri\src-tauri"
if (!(Test-Path $rustRoot)) {
  throw "未找到目录: $rustRoot"
}

New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null

Write-Host "[1/4] cargo build --release --bin server_only..."
Push-Location $rustRoot
$env:RUSTFLAGS="-C target-feature=+crt-static"
$target = ""
if ($env:OS -eq "Windows_NT") {
  cargo build --release --no-default-features --bin server_only
  $target = "native"
} else {
  cargo build --release --no-default-features --bin server_only --target x86_64-pc-windows-gnu
  $target = "x86_64-pc-windows-gnu"
}
$env:RUSTFLAGS=""
Pop-Location

if ($target -eq "native") {
  $exeSrc = Join-Path $rustRoot "target\release\server_only.exe"
} else {
  $exeSrc = Join-Path $rustRoot "target\x86_64-pc-windows-gnu\release\server_only.exe"
}
if (!(Test-Path $exeSrc)) {
  throw "构建成功但未找到: $exeSrc"
}

Write-Host "[2/4] copy rust-agent.exe..."
$exeDst = Join-Path $OutputDir "rust-agent.exe"
Copy-Item -Force $exeSrc $exeDst

if (![string]::IsNullOrWhiteSpace($SumatraExe)) {
  if (!(Test-Path $SumatraExe)) {
    throw "未找到 SumatraPDF.exe: $SumatraExe"
  }
  Write-Host "[3/4] copy embedded SumatraPDF..."
  $sumatraDir = Join-Path $OutputDir "SumatraPDF"
  New-Item -ItemType Directory -Force -Path $sumatraDir | Out-Null
  Copy-Item -Force $SumatraExe (Join-Path $sumatraDir "SumatraPDF.exe")
} else {
  Write-Host "[3/4] skip Sumatra copy (未提供 -SumatraExe)"
}

Write-Host "[4/4] generate start-rust-agent.bat..."
$bat = @"
@echo off
setlocal
cd /d "%~dp0"
set PRINT_AGENT_PORT=17891
set PRINT_AGENT_BACKEND=http://127.0.0.1:18080
set LOG_DIR=%~dp0logs
if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"
set LAUNCH_LOG=%LOG_DIR%\rust-agent-launcher.log
echo [%date% %time%] launcher start>>"%LAUNCH_LOG%"
rem 可选覆盖:
rem set PRINT_AGENT_SUMATRA=C:\Apps\SumatraPDF\SumatraPDF.exe
if /I "%PROCESSOR_ARCHITECTURE%"=="ARM64" (
  set PRINT_AGENT_SUMATRA=%~dp0SumatraPDF\SumatraPDF-arm64.exe
) else (
  set PRINT_AGENT_SUMATRA=%~dp0SumatraPDF\SumatraPDF-x64.exe
)
if not exist "%PRINT_AGENT_SUMATRA%" set PRINT_AGENT_SUMATRA=%~dp0SumatraPDF\SumatraPDF.exe
taskkill /F /IM rust-agent.exe >nul 2>nul
if not exist "%~dp0rust-agent.exe" (
  echo [%date% %time%] ERROR exe not found: %~dp0rust-agent.exe>>"%LAUNCH_LOG%"
  exit /b 1
)
echo [%date% %time%] starting exe on port=%PRINT_AGENT_PORT% backend=%PRINT_AGENT_BACKEND%>>"%LAUNCH_LOG%"
start "" /min cmd /c ""%~dp0rust-agent.exe" 1>>"%LOG_DIR%\rust-agent-stdout.log" 2>&1"
echo [%date% %time%] start command issued>>"%LAUNCH_LOG%"
"@
$batPath = Join-Path $OutputDir "start-rust-agent.bat"
Set-Content -Path $batPath -Value $bat -Encoding ASCII

$vbs = @"
On Error Resume Next
Set ws = CreateObject("Wscript.Shell")
Set fso = CreateObject("Scripting.FileSystemObject")
base = fso.GetParentFolderName(WScript.ScriptFullName)
logDir = base & "\logs"
If Not fso.FolderExists(logDir) Then
  fso.CreateFolder(logDir)
End If
logFile = logDir & "\rust-agent-vbs.log"
Set lf = fso.OpenTextFile(logFile, 8, True)
lf.WriteLine Now & " vbs start"
exeCmd = Chr(34) & base & "\rust-agent.exe" & Chr(34)
ws.CurrentDirectory = base
Set env = ws.Environment("PROCESS")
env("PRINT_AGENT_PORT") = "17891"
env("PRINT_AGENT_BACKEND") = "http://127.0.0.1:18080"
ws.Run "cmd.exe /c taskkill /F /IM rust-agent.exe >nul 2>nul", 0, True
lf.WriteLine Now & " run: taskkill rust-agent.exe"
ws.Run exeCmd, 0, False
lf.WriteLine Now & " run: " & exeCmd & " err=" & Err.Number & " " & Err.Description
lf.Close
"@
$vbsPath = Join-Path $OutputDir "start-rust-agent-hidden.vbs"
Set-Content -Path $vbsPath -Value $vbs -Encoding ASCII

Write-Host ""
Write-Host "完成。输出目录: $OutputDir"
Write-Host "可直接分发整个目录；若含 SumatraPDF 子目录则可开箱即用。"
