fn main() {
    if std::env::var("CARGO_FEATURE_DESKTOP_APP").is_ok() {
        tauri_build::build();
    }
}
