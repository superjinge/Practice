pub mod http_local;
pub mod logger;
pub mod print_job;

#[cfg(feature = "desktop-app")]
use std::sync::atomic::{AtomicU16, Ordering};
#[cfg(feature = "desktop-app")]
use std::thread;

#[cfg(feature = "desktop-app")]
use tauri::Manager;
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

            let show = MenuItem::with_id(app, "show", "打开窗口", true, None::<&str>)?;
            let quit = MenuItem::with_id(app, "quit", "退出", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show, &quit])?;

            let _tray = TrayIconBuilder::new()
                .menu(&menu)
                .tooltip("打印代理（HTTP 端口见 PRINT_AGENT_PORT）")
                .show_menu_on_left_click(true)
                .on_menu_event(|app, event| match event.id().as_ref() {
                    "quit" => {
                        app.exit(0);
                    }
                    "show" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.set_focus();
                        }
                    }
                    _ => {}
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
