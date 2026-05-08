pub mod http_local;
pub mod logger;
pub mod print_job;

#[cfg(feature = "desktop-app")]
use std::path::{Path, PathBuf};
#[cfg(feature = "desktop-app")]
use std::process::Command;
#[cfg(feature = "desktop-app")]
use std::sync::atomic::{AtomicU16, Ordering};
#[cfg(feature = "desktop-app")]
use std::thread;

#[cfg(feature = "desktop-app")]
use tauri::menu::{Menu, MenuItem};
#[cfg(feature = "desktop-app")]
use tauri::tray::TrayIconBuilder;

#[cfg(feature = "desktop-app")]
static AGENT_PORT: AtomicU16 = AtomicU16::new(17890);
#[cfg(feature = "desktop-app")]
const LOG_FILE_NAME: &str = "rust-agent.log";

#[cfg(feature = "desktop-app")]
#[tauri::command]
fn agent_port() -> u16 {
    AGENT_PORT.load(Ordering::Relaxed)
}

#[cfg(feature = "desktop-app")]
#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    crate::logger::init("rust-agent.log");
    std::panic::set_hook(Box::new(|info| {
        crate::logger::error(&format!("panic: {info}"));
    }));

    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![agent_port])
        .setup(|app| {
            let port: u16 = std::env::var("PRINT_AGENT_PORT")
                .ok()
                .and_then(|s| s.parse().ok())
                .filter(|p| *p > 0)
                .unwrap_or(17890);
            AGENT_PORT.store(port, Ordering::Relaxed);

            let backend = std::env::var("PRINT_AGENT_BACKEND")
                .unwrap_or_else(|_| "http://127.0.0.1:8080".into());

            crate::logger::info(&format!(
                "desktop tray agent starting on 127.0.0.1:{port}, backend={backend}"
            ));

            let client = reqwest::Client::builder()
                .connect_timeout(std::time::Duration::from_secs(10))
                .timeout(std::time::Duration::from_secs(120))
                .build()
                .expect("http client");

            let state = http_local::AppState {
                backend_base: backend,
                client,
            };

            thread::spawn(move || {
                let rt = tokio::runtime::Builder::new_multi_thread()
                    .enable_all()
                    .build()
                    .expect("tokio runtime");
                rt.block_on(async move {
                    http_local::run_server(port, state).await;
                });
            });

            let status = MenuItem::with_id(
                app,
                "status",
                format!("状态：运行中 (127.0.0.1:{port})"),
                false,
                None::<&str>,
            )?;
            let printer_manage =
                MenuItem::with_id(app, "printer_manage", "打印机管理", true, None::<&str>)?;
            let view_logs = MenuItem::with_id(app, "view_logs", "查看日志", true, None::<&str>)?;
            let test_print =
                MenuItem::with_id(app, "test_print", "测试打印", true, None::<&str>)?;
            let restart =
                MenuItem::with_id(app, "restart_service", "重启服务", true, None::<&str>)?;
            let quit = MenuItem::with_id(app, "quit", "退出", true, None::<&str>)?;
            let menu = Menu::with_items(
                app,
                &[
                    &status,
                    &printer_manage,
                    &view_logs,
                    &test_print,
                    &restart,
                    &quit,
                ],
            )?;

            let tooltip = format!("打印代理 · 127.0.0.1:{port}");
            let mut tray = TrayIconBuilder::new().menu(&menu).tooltip(&tooltip);
            if let Some(icon) = app.default_window_icon() {
                tray = tray.icon(icon.clone());
            }
            let _tray = tray
                .show_menu_on_left_click(true)
                .on_menu_event(|app, event| {
                    match event.id().as_ref() {
                        "printer_manage" => {
                            if let Err(e) = open_printer_management() {
                                crate::logger::warn(&format!("open printer manage failed: {}", e));
                            }
                        }
                        "view_logs" => {
                            if let Err(e) = open_in_file_manager(&log_file_path()) {
                                crate::logger::warn(&format!("open logs failed: {}", e));
                            }
                        }
                        "test_print" => {
                            let port = AGENT_PORT.load(Ordering::Relaxed);
                            let payload = build_test_pdf(port);
                            if let Err(e) = print_job::print_pdf_bytes(&payload, None) {
                                crate::logger::error(&format!("test print failed: {}", e));
                            } else {
                                crate::logger::info("test print submitted");
                            }
                        }
                        "restart_service" => {
                            if let Err(e) = restart_self() {
                                crate::logger::error(&format!("restart service failed: {}", e));
                            } else {
                                app.exit(0);
                            }
                        }
                        "quit" => {
                            app.exit(0);
                        }
                        _ => {}
                    }
                })
                .build(app)?;

            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}

#[cfg(not(feature = "desktop-app"))]
pub fn run() {
    panic!("desktop-app feature is disabled");
}

#[cfg(feature = "desktop-app")]
fn open_printer_management() -> Result<(), String> {
    #[cfg(target_os = "windows")]
    {
        Command::new("control")
            .arg("printers")
            .spawn()
            .map_err(|e| e.to_string())?;
        return Ok(());
    }

    #[cfg(target_os = "macos")]
    {
        Command::new("open")
            .arg("x-apple.systempreferences:com.apple.preference.printers")
            .spawn()
            .map_err(|e| e.to_string())?;
        return Ok(());
    }

    #[cfg(target_os = "linux")]
    {
        Command::new("xdg-open")
            .arg("settings://printers")
            .spawn()
            .map_err(|e| e.to_string())?;
        return Ok(());
    }

    #[allow(unreachable_code)]
    Err("unsupported platform".into())
}

#[cfg(feature = "desktop-app")]
fn open_in_file_manager(target: &Path) -> Result<(), String> {
    #[cfg(target_os = "windows")]
    {
        let mut cmd = Command::new("explorer");
        if target.is_file() {
            cmd.arg("/select,").arg(target);
        } else {
            cmd.arg(target);
        }
        cmd.spawn().map_err(|e| e.to_string())?;
        return Ok(());
    }

    #[cfg(target_os = "macos")]
    {
        if target.is_file() {
            Command::new("open")
                .arg("-R")
                .arg(target)
                .spawn()
                .map_err(|e| e.to_string())?;
        } else {
            Command::new("open")
                .arg(target)
                .spawn()
                .map_err(|e| e.to_string())?;
        }
        return Ok(());
    }

    #[cfg(target_os = "linux")]
    {
        let open_target = if target.is_file() {
            target
                .parent()
                .map(Path::to_path_buf)
                .unwrap_or_else(|| PathBuf::from("."))
        } else {
            target.to_path_buf()
        };
        Command::new("xdg-open")
            .arg(open_target)
            .spawn()
            .map_err(|e| e.to_string())?;
        return Ok(());
    }

    #[allow(unreachable_code)]
    Err("unsupported platform".into())
}

#[cfg(feature = "desktop-app")]
fn restart_self() -> Result<(), String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let args: Vec<_> = std::env::args_os().skip(1).collect();
    Command::new(exe)
        .args(args)
        .spawn()
        .map_err(|e| e.to_string())?;
    Ok(())
}

#[cfg(feature = "desktop-app")]
fn log_file_path() -> PathBuf {
    let base = std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(Path::to_path_buf))
        .unwrap_or_else(|| std::env::current_dir().unwrap_or_else(|_| PathBuf::from(".")));
    base.join("logs").join(LOG_FILE_NAME)
}

#[cfg(feature = "desktop-app")]
fn build_test_pdf(port: u16) -> Vec<u8> {
    let line1 = "Print Agent Test Page";
    let line2 = format!("Localhost API: 127.0.0.1:{port}");
    let stream = format!(
        "BT\n/F1 20 Tf\n36 780 Td\n({}) Tj\n0 -26 Td\n({}) Tj\nET\n",
        pdf_escape(line1),
        pdf_escape(&line2)
    );
    let content = format!("<< /Length {} >>\nstream\n{}endstream", stream.len(), stream);
    let objects = vec![
        "<< /Type /Catalog /Pages 2 0 R >>".to_string(),
        "<< /Type /Pages /Kids [3 0 R] /Count 1 >>".to_string(),
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>".to_string(),
        content,
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_string(),
    ];
    build_pdf_bytes(&objects)
}

#[cfg(feature = "desktop-app")]
fn build_pdf_bytes(objects: &[String]) -> Vec<u8> {
    let mut out = b"%PDF-1.4\n".to_vec();
    let mut offsets: Vec<usize> = Vec::with_capacity(objects.len() + 1);
    offsets.push(0);
    for (idx, obj) in objects.iter().enumerate() {
        offsets.push(out.len());
        let n = idx + 1;
        out.extend(format!("{n} 0 obj\n{obj}\nendobj\n").as_bytes());
    }

    let startxref = out.len();
    out.extend(format!("xref\n0 {}\n", objects.len() + 1).as_bytes());
    out.extend(b"0000000000 65535 f \n");
    for off in offsets.iter().skip(1) {
        out.extend(format!("{off:010} 00000 n \n").as_bytes());
    }
    out.extend(
        format!(
            "trailer\n<< /Size {} /Root 1 0 R >>\nstartxref\n{}\n%%EOF\n",
            objects.len() + 1,
            startxref
        )
        .as_bytes(),
    );
    out
}

#[cfg(feature = "desktop-app")]
fn pdf_escape(raw: &str) -> String {
    raw.replace('\\', "\\\\")
        .replace('(', "\\(")
        .replace(')', "\\)")
}
