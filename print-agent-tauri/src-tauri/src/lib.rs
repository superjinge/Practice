pub mod http_local;
pub mod logger;
pub mod print_job;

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

            let quit = MenuItem::with_id(app, "quit", "退出", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&quit])?;

            let tooltip = format!("打印代理 · 127.0.0.1:{port}");
            let mut tray = TrayIconBuilder::new().menu(&menu).tooltip(&tooltip);
            if let Some(icon) = app.default_window_icon() {
                tray = tray.icon(icon.clone());
            }
            let _tray = tray
                .show_menu_on_left_click(true)
                .on_menu_event(|app, event| {
                    if event.id().as_ref() == "quit" {
                        app.exit(0);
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
