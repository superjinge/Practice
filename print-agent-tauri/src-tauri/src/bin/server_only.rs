#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

#[path = "../http_local.rs"]
mod http_local;
#[path = "../logger.rs"]
mod logger;
#[path = "../print_job.rs"]
mod print_job;

use http_local::AppState;

#[tokio::main]
async fn main() {
    logger::init("rust-agent.log");
    std::panic::set_hook(Box::new(|info| {
        logger::error(&format!("panic: {info}"));
    }));
    let port: u16 = std::env::var("PRINT_AGENT_PORT")
        .ok()
        .and_then(|s| s.parse().ok())
        .filter(|p| *p > 0)
        .unwrap_or(17891);

    let backend = std::env::var("PRINT_AGENT_BACKEND")
        .unwrap_or_else(|_| "http://127.0.0.1:8080".into());

    let client = reqwest::Client::builder()
        .connect_timeout(std::time::Duration::from_secs(10))
        .timeout(std::time::Duration::from_secs(120))
        .build()
        .expect("http client");

    let state = AppState {
        port,
        backend_base: backend.clone(),
        client,
    };

    logger::info(&format!(
        "Rust print agent(server_only) listening on 127.0.0.1:{port}, backend={backend}"
    ));
    if let Err(e) = http_local::run_server(port, state).await {
        logger::error(&format!("server_only stopped: {}", e));
    }
}
