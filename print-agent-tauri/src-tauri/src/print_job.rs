use std::io::Write;
#[cfg(windows)]
use std::path::PathBuf;
use std::process::Command;
#[cfg(windows)]
use std::{fs, io, thread, time::Duration};

#[cfg(windows)]
use crate::logger;

#[cfg(unix)]
pub fn list_printers() -> Result<(Vec<String>, String), String> {
    let out = Command::new("sh")
        .args([
            "-c",
            "lpstat -a 2>/dev/null | sed -E 's/(正在接受请求.*|accepting requests since.*)$//' | sed 's/[[:space:]]*$//'",
        ])
        .output()
        .map_err(|e| e.to_string())?;
    if !out.status.success() {
        return Err(String::from_utf8_lossy(&out.stderr).to_string());
    }
    let mut names = Vec::new();
    let mut seen = std::collections::BTreeSet::new();
    for line in String::from_utf8_lossy(&out.stdout).lines() {
        let name = line.trim();
        if name.is_empty() {
            continue;
        }
        if seen.insert(name.to_string()) {
            names.push(name.to_string());
        }
    }
    let mut def = String::new();
    if let Ok(out) = Command::new("sh")
        .args([
            "-c",
            "lpstat -d 2>/dev/null | sed -E 's/.*[:：]//' | sed 's/[[:space:]]*$//'",
        ])
        .output()
    {
        def = String::from_utf8_lossy(&out.stdout).trim().to_string();
    }
    Ok((names, def))
}

#[cfg(windows)]
pub fn list_printers() -> Result<(Vec<String>, String), String> {
    logger::info("windows list_printers start");
    let raw = powershell_printers_json()?;
    if raw.is_empty() {
        return Ok((Vec::new(), String::new()));
    }
    #[derive(serde::Deserialize)]
    struct Row {
        #[serde(rename = "Name")]
        name: String,
        #[serde(rename = "IsDefault")]
        #[serde(default)]
        is_default: bool,
        #[serde(rename = "Default")]
        #[serde(default)]
        default: bool,
    }
    let mut names = Vec::new();
    let mut def = String::new();
    if raw.starts_with('[') {
        let rows: Vec<Row> = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        for r in rows {
            if !r.name.is_empty() {
                names.push(r.name.clone());
            }
            if r.is_default || r.default {
                def = r.name;
            }
        }
    } else {
        let r: Row = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        if !r.name.is_empty() {
            names.push(r.name.clone());
        }
        if r.is_default || r.default {
            def = r.name;
        }
    }
    logger::info(&format!(
        "windows list_printers done count={} default={}",
        names.len(),
        def
    ));
    Ok((names, def))
}

#[cfg(windows)]
fn powershell_printers_json() -> Result<String, String> {
    let scripts = [
        "$ErrorActionPreference='Stop';$json = Get-CimInstance Win32_Printer | Select-Object Name,Default | ConvertTo-Json -Compress -Depth 3; [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($json))",
        "$ErrorActionPreference='Stop';$json = Get-Printer | Select-Object Name,IsDefault | ConvertTo-Json -Compress -Depth 3; [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($json))",
    ];
    let mut last_err = String::new();
    for script in scripts {
        logger::info("powershell query printers attempt");
        let out = powershell_command(script)
            .output()
            .map_err(|e| e.to_string())?;
        if !out.status.success() {
            last_err = String::from_utf8_lossy(&out.stderr).to_string();
            logger::warn(&format!("powershell query failed: {}", last_err));
            continue;
        }
        let b64 = decode_powershell_output(&out.stdout).trim().to_string();
        if b64.is_empty() {
            continue;
        }
        let decoded = base64::Engine::decode(
            &base64::engine::general_purpose::STANDARD,
            b64.as_bytes(),
        )
        .map_err(|e| e.to_string())?;
        let raw = String::from_utf8(decoded)
            .map_err(|e| e.to_string())?
            .trim()
            .to_string();
        if !raw.is_empty() {
            logger::info("powershell query printers success");
            return Ok(raw);
        }
    }
    Err(if last_err.is_empty() {
        "无法获取打印机列表".into()
    } else {
        last_err
    })
}

#[cfg(windows)]
fn powershell_command(script: &str) -> Command {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x08000000;
    let mut cmd = Command::new("powershell");
    cmd.args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script]);
    cmd.creation_flags(CREATE_NO_WINDOW);
    cmd
}

#[cfg(windows)]
fn decode_powershell_output(out: &[u8]) -> String {
    let b = out;
    if b.len() >= 2 {
        // UTF-16 LE BOM
        if b[0] == 0xFF && b[1] == 0xFE {
            return decode_utf16_le(&b[2..]);
        }
        // UTF-16 BE BOM
        if b[0] == 0xFE && b[1] == 0xFF {
            return decode_utf16_be(&b[2..]);
        }
    }
    if looks_like_utf16_le(b) {
        return decode_utf16_le(b);
    }
    String::from_utf8_lossy(b).to_string()
}

#[cfg(windows)]
fn looks_like_utf16_le(b: &[u8]) -> bool {
    if b.len() < 4 {
        return false;
    }
    let mut nulls = 0usize;
    let mut samples = 0usize;
    for i in (1..b.len()).step_by(2) {
        samples += 1;
        if b[i] == 0 {
            nulls += 1;
        }
    }
    samples > 0 && (nulls * 100 / samples) > 40
}

#[cfg(windows)]
fn decode_utf16_le(b: &[u8]) -> String {
    let mut u16s = Vec::with_capacity(b.len() / 2);
    let mut i = 0usize;
    while i + 1 < b.len() {
        u16s.push(u16::from_le_bytes([b[i], b[i + 1]]));
        i += 2;
    }
    String::from_utf16_lossy(&u16s)
}

#[cfg(windows)]
fn decode_utf16_be(b: &[u8]) -> String {
    let mut u16s = Vec::with_capacity(b.len() / 2);
    let mut i = 0usize;
    while i + 1 < b.len() {
        u16s.push(u16::from_be_bytes([b[i], b[i + 1]]));
        i += 2;
    }
    String::from_utf16_lossy(&u16s)
}

#[cfg(unix)]
pub fn print_pdf_path(path: &std::path::Path, printer_name: Option<&str>) -> Result<(), String> {
    let mut cmd = Command::new("lp");
    if let Some(p) = printer_name {
        if !p.is_empty() {
            cmd.arg("-d").arg(p);
        }
    }
    cmd.arg(path);
    let out = cmd.output().map_err(|e| e.to_string())?;
    if !out.status.success() {
        return Err(String::from_utf8_lossy(&out.stderr).to_string());
    }
    Ok(())
}

#[cfg(windows)]
pub fn print_pdf_path(path: &std::path::Path, printer_name: Option<&str>) -> Result<(), String> {
    let sumatra = resolve_sumatra_path()?;
    logger::info(&format!(
        "windows print_pdf_path sumatra={} printer={}",
        sumatra.display(),
        printer_name.unwrap_or_default()
    ));
    let staged = stage_pdf_for_sumatra(path)?;
    logger::info(&format!("windows staged pdf={}", staged.display()));
    let mut cmd = Command::new(sumatra);
    if let Some(p) = printer_name {
        if !p.is_empty() {
            cmd.arg("-print-to").arg(p);
        } else {
            cmd.arg("-print-to-default");
        }
    } else {
        cmd.arg("-print-to-default");
    }
    // Avoid -silent for better compatibility across Sumatra portable variants.
    cmd.arg(&staged);
    let out = cmd.output().map_err(|e| e.to_string())?;
    delayed_remove(staged);
    if !out.status.success() {
        let msg = String::from_utf8_lossy(&out.stderr).to_string();
        logger::error(&format!("sumatra print failed: {}", msg));
        return Err(msg);
    }
    logger::info("sumatra print command success");
    Ok(())
}

#[cfg(windows)]
fn stage_pdf_for_sumatra(src: &std::path::Path) -> Result<PathBuf, String> {
    let spool_dir = std::env::temp_dir().join("print-agent-spool");
    fs::create_dir_all(&spool_dir).map_err(|e| e.to_string())?;
    let dst = spool_dir.join(format!(
        "print-{}.pdf",
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map_err(|e| e.to_string())?
            .as_nanos()
    ));
    let mut r = fs::File::open(src).map_err(|e| e.to_string())?;
    let mut w = fs::File::create(&dst).map_err(|e| e.to_string())?;
    io::copy(&mut r, &mut w).map_err(|e| e.to_string())?;
    Ok(dst)
}

#[cfg(windows)]
fn delayed_remove(p: PathBuf) {
    thread::spawn(move || {
        thread::sleep(Duration::from_secs(120));
        let _ = fs::remove_file(p);
    });
}

#[cfg(windows)]
fn resolve_sumatra_path() -> Result<PathBuf, String> {
    let mut tried: Vec<String> = Vec::new();
    let mut try_path = |p: PathBuf| -> Option<PathBuf> {
        if p.as_os_str().is_empty() {
            return None;
        }
        tried.push(p.display().to_string());
        if p.exists() {
            Some(p)
        } else {
            None
        }
    };

    let env = std::env::var("PRINT_AGENT_SUMATRA").unwrap_or_default();
    let env = env.trim();
    if !env.is_empty() {
        if let Some(p) = try_path(PathBuf::from(env)) {
            logger::info(&format!("sumatra from env: {}", p.display()));
            return Ok(p);
        }
    }

    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            let candidates = [
                dir.join("SumatraPDF").join("SumatraPDF.exe"),
                dir.join("SumatraPDF.exe"),
            ];
            for c in candidates {
                if let Some(c) = try_path(c) {
                    logger::info(&format!("sumatra from exe dir: {}", c.display()));
                    return Ok(c);
                }
            }
        }
    }

    for key in ["ProgramFiles", "ProgramFiles(x86)"] {
        if let Ok(root) = std::env::var(key) {
            if root.trim().is_empty() {
                continue;
            }
            let candidates = [
                PathBuf::from(&root).join("SumatraPDF").join("SumatraPDF.exe"),
                PathBuf::from(&root).join("SumatraPDF.exe"),
            ];
            for c in candidates {
                if let Some(c) = try_path(c) {
                    logger::info(&format!("sumatra from ProgramFiles: {}", c.display()));
                    return Ok(c);
                }
            }
        }
    }

    if let Ok(found) = {
        use std::os::windows::process::CommandExt;
        const CREATE_NO_WINDOW: u32 = 0x08000000;
        let mut c = Command::new("where");
        c.arg("SumatraPDF.exe");
        c.creation_flags(CREATE_NO_WINDOW);
        c.output()
    } {
        if found.status.success() {
            let first = String::from_utf8_lossy(&found.stdout)
                .lines()
                .map(str::trim)
                .find(|s| !s.is_empty())
                .unwrap_or_default()
                .to_string();
            if !first.is_empty() {
                logger::info(&format!("sumatra from where: {}", first));
                return Ok(PathBuf::from(first));
            }
        }
    }

    Err(format!(
        "Windows 静默打印未找到 SumatraPDF.exe。已尝试: {}。请内置到程序目录（SumatraPDF/SumatraPDF.exe）或设置 PRINT_AGENT_SUMATRA",
        tried.join("; ")
    ))
}

pub fn print_pdf_bytes(data: &[u8], printer_name: Option<&str>) -> Result<(), String> {
    let mut tmp = tempfile::Builder::new()
        .prefix("print-agent-")
        .suffix(".pdf")
        .tempfile()
        .map_err(|e| e.to_string())?;
    tmp.write_all(data).map_err(|e| e.to_string())?;
    let path = tmp.path().to_path_buf();
    print_pdf_path(&path, printer_name)?;
    Ok(())
}

pub fn runtime_readiness() -> Result<(), String> {
    #[cfg(windows)]
    {
        let _ = resolve_sumatra_path()?;
        return Ok(());
    }

    #[cfg(unix)]
    {
        let out = Command::new("sh")
            .args([
                "-c",
                "command -v lp >/dev/null 2>&1 && command -v lpstat >/dev/null 2>&1",
            ])
            .output()
            .map_err(|e| e.to_string())?;
        if !out.status.success() {
            return Err("未检测到 lp/lpstat，请先安装并配置 CUPS".into());
        }
        return Ok(());
    }

    #[allow(unreachable_code)]
    Err("unsupported platform".into())
}
