#define AppName "Print Agent Go"
#define AppVersion "0.1.0"
#define AppPublisher "Example"
#define AppExeName "print-agent.exe"
#define BuildDir "..\..\dist\go-agent-win"

[Setup]
AppId={{8B1F2B8E-7F0B-40FB-9B83-1AA8A6D0B1A1}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher={#AppPublisher}
DefaultDirName={autopf}\PrintAgentGo
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
OutputDir=..\..\dist\installer
OutputBaseFilename=print-agent-go-setup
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
Name: "firewall"; Description: "添加本地端口 17890 防火墙入站规则"; GroupDescription: "附加任务:"

[Files]
Source: "{#BuildDir}\print-agent.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#BuildDir}\start-go-agent.bat"; DestDir: "{app}"; Flags: ignoreversion
Source: "{#BuildDir}\SumatraPDF\*"; DestDir: "{app}\SumatraPDF"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; \
  ValueType: string; ValueName: "PrintAgentGo"; ValueData: """{app}\{#AppExeName}"""; \
  Flags: uninsdeletevalue; Tasks: autostart

[Run]
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""PrintAgentGo Local 17890"""; \
  Flags: runhidden waituntilterminated; Tasks: firewall
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""PrintAgentGo Local 17890"" dir=in action=allow protocol=TCP localport=17890"; \
  Flags: runhidden waituntilterminated; Tasks: firewall
Filename: "{app}\{#AppExeName}"; Description: "立即启动 {#AppName}"; \
  Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""PrintAgentGo Local 17890"""; \
  Flags: runhidden waituntilterminated
