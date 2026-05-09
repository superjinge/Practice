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
use tauri::webview::WebviewWindowBuilder;
#[cfg(feature = "desktop-app")]
use tauri::{Manager, WebviewUrl};

#[cfg(feature = "desktop-app")]
static AGENT_PORT: AtomicU16 = AtomicU16::new(17891);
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
                .unwrap_or(17891);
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
                port,
                backend_base: backend,
                client,
            };

            thread::spawn(move || {
                let rt = tokio::runtime::Builder::new_multi_thread()
                    .enable_all()
                    .build()
                    .expect("tokio runtime");
                let res = rt.block_on(async move { http_local::run_server(port, state).await });
                if let Err(e) = res {
                    crate::logger::error(&format!("http server stopped: {}", e));
                    show_startup_error(port, &e);
                }
            });

            let status = MenuItem::with_id(
                app,
                "status",
                format!("Rust 状态：运行中 (127.0.0.1:{port})"),
                false,
                None::<&str>,
            )?;
            let diagnostic_panel =
                MenuItem::with_id(app, "diagnostic_panel", "诊断面板", true, None::<&str>)?;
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
                    &diagnostic_panel,
                    &view_logs,
                    &test_print,
                    &restart,
                    &quit,
                ],
            )?;

            let tooltip = format!("Rust 打印代理 · 127.0.0.1:{port}");
            // Keep menu alive for the whole app lifetime.
            let menu = Box::leak(Box::new(menu));
            let mut tray = TrayIconBuilder::with_id("rust-agent-tray")
                .menu(menu)
                .tooltip(&tooltip);
            if let Some(icon) = app.default_window_icon() {
                tray = tray.icon(icon.clone());
            }
            let tray_icon = tray
                .show_menu_on_left_click(true)
                .on_menu_event(|app, event| {
                    match event.id().as_ref() {
                        "diagnostic_panel" => {
                            let port = AGENT_PORT.load(Ordering::Relaxed);
                            if let Err(e) = open_diagnostic_panel(app, port) {
                                crate::logger::warn(&format!("open diagnostic panel failed: {}", e));
                            }
                        }
                        "view_logs" => {
                            if let Err(e) = open_in_file_manager(&log_file_path()) {
                                crate::logger::warn(&format!("open logs failed: {}", e));
                            }
                        }
                        "test_print" => {
                            let port = AGENT_PORT.load(Ordering::Relaxed);
                            let payload = print_job::test_page_pdf(port);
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
            // Keep tray icon alive for the whole app lifetime.
            std::mem::forget(tray_icon);
            crate::logger::info("tray initialized: rust-agent-tray");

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
fn open_diagnostic_panel(app: &tauri::AppHandle, port: u16) -> Result<(), String> {
    let href = format!("http://127.0.0.1:{port}/ui");
    let u = href.parse::<url::Url>().map_err(|e| e.to_string())?;
    let webview_url = WebviewUrl::External(u.clone());

    if let Some(w) = app.get_webview_window("diagnostic") {
        w.navigate(u).map_err(|e| e.to_string())?;
        let _ = w.show();
        let _ = w.set_focus();
        return Ok(());
    }

    WebviewWindowBuilder::new(app, "diagnostic", webview_url)
        .title("HIS Print Agent · 诊断")
        .inner_size(580.0, 780.0)
        .build()
        .map_err(|e| e.to_string())?;
    Ok(())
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
fn show_startup_error(port: u16, detail: &str) {
    #[cfg(target_os = "macos")]
    {
        let safe = detail.replace('\\', "\\\\").replace('"', "\\\"");
        let script = format!(
            "display alert \"Rust Print Agent 启动失败\" message \"端口 {port} 可能已占用，详情: {safe}\" as critical"
        );
        let _ = Command::new("osascript").arg("-e").arg(script).spawn();
    }
    #[cfg(not(target_os = "macos"))]
    {
        let _ = (port, detail);
    }
}

