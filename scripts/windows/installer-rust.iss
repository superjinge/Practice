#define AppName "Print Agent Rust"
#define AppVersion "0.1.0"
#define AppPublisher "Example"
#define AppExeName "rust-agent.exe"
#define BuildDir "..\..\dist\rust-agent-win"

[Setup]
AppId={{4D283F8C-BF3F-4A21-9B72-0F8D6E1E6C2B}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher={#AppPublisher}
DefaultDirName={autopf}\PrintAgentRust
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
OutputDir=..\..\dist\installer
OutputBaseFilename=print-agent-rust-setup
Compression=lzma
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
UninstallDisplayIcon={app}\{#AppExeName}

[Languages]
Name: "chinesesimp"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "autostart"; Description: "开机自动启动代理"; GroupDescription: "附加任务:"
Name: "firewall"; Description: "添加本地端口 17891 防火墙入站规则"; GroupDescription: "附加任务:"

[Files]
Source: "{#BuildDir}\rust-agent.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#BuildDir}\start-rust-agent.bat"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#BuildDir}\SumatraPDF\*"; DestDir: "{app}\SumatraPDF"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; \
  ValueType: string; ValueName: "PrintAgentRust"; ValueData: """{app}\{#AppExeName}"""; \
  Flags: uninsdeletevalue; Tasks: autostart

[Run]
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""PrintAgentRust Local 17891"""; \
  Flags: runhidden waituntilterminated; Tasks: firewall
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""PrintAgentRust Local 17891"" dir=in action=allow protocol=TCP localport=17891"; \
  Flags: runhidden waituntilterminated; Tasks: firewall
Filename: "{app}\{#AppExeName}"; Description: "立即启动 {#AppName}"; \
  Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""PrintAgentRust Local 17891"""; \
  Flags: runhidden waituntilterminated
