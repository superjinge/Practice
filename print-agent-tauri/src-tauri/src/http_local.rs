use std::collections::{BTreeMap, HashMap};

use axum::body::Bytes;
use axum::extract::{Query, State};
use base64::{engine::general_purpose, Engine as _};
use axum::http::{header::CONTENT_TYPE, HeaderMap, StatusCode};
use axum::response::{Html, IntoResponse, Response};
use axum::routing::get;
use axum::{Json, Router};
use serde::Deserialize;
use serde_json::{json, Value};
use tower_http::cors::{Any, CorsLayer};

use crate::logger;
use crate::print_job;

const PANEL_HTML: &str = include_str!(concat!(
    env!("CARGO_MANIFEST_DIR"),
    "/../../print-agent-go/internal/server/web/panel.html"
));

#[derive(Clone)]
pub struct AppState {
    pub port: u16,
    pub backend_base: String,
    pub client: reqwest::Client,
}

#[derive(Deserialize, Default)]
pub struct PrinterQuery {
    pub printer: Option<String>,
}

pub async fn run_server(port: u16, state: AppState) -> Result<(), String> {
    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers(Any);

    let app = Router::new()
        .route("/health", get(health))
        .route("/ready", get(ready))
        .route("/printers", get(printers))
        .route("/ui", get(serve_panel))
        .route("/v1/runtime-config", get(runtime_config))
        .route("/v1/test-print", axum::routing::post(test_print))
        .route("/v1/print-pdf", axum::routing::post(print_pdf))
        .route("/v1/fetch-and-print", axum::routing::post(fetch_and_print))
        .layer(cors)
        .with_state(state);

    let addr = format!("127.0.0.1:{port}");
    logger::info(&format!("http server binding {}", addr));
    let listener = match tokio::net::TcpListener::bind(&addr).await {
        Ok(l) => l,
        Err(e) => return Err(format!("bind failed {}: {}", addr, e)),
    };
    logger::info("http server bind success");
    if let Err(e) = axum::serve(listener, app).await {
        return Err(format!("axum serve failed: {}", e));
    }
    Ok(())
}

async fn health() -> Json<Value> {
    Json(json!({
        "ok": true,
        "service": "print-agent-rust",
        "version": env!("CARGO_PKG_VERSION")
    }))
}

async fn ready() -> Response {
    let mut checks = Vec::new();
    let mut ok = true;

    match print_job::runtime_readiness() {
        Ok(_) => checks.push(json!({
            "name": "print-runtime",
            "ok": true,
            "message": "runtime ready"
        })),
        Err(e) => {
            ok = false;
            checks.push(json!({
                "name": "print-runtime",
                "ok": false,
                "message": e
            }));
        }
    }

    match print_job::list_printers() {
        Ok((printers, default_printer)) => checks.push(json!({
            "name": "printers",
            "ok": true,
            "count": printers.len(),
            "defaultPrinter": default_printer
        })),
        Err(e) => {
            ok = false;
            checks.push(json!({
                "name": "printers",
                "ok": false,
                "message": e
            }));
        }
    }

    let body = Json(json!({
        "ok": ok,
        "service": "print-agent-rust",
        "version": env!("CARGO_PKG_VERSION"),
        "checks": checks
    }));
    let status = if ok {
        StatusCode::OK
    } else {
        StatusCode::SERVICE_UNAVAILABLE
    };
    (status, body).into_response()
}

async fn serve_panel() -> Html<&'static str> {
    Html(PANEL_HTML)
}

async fn runtime_config(State(state): State<AppState>) -> Json<Value> {
    Json(json!({
        "port": state.port,
        "backendBase": state.backend_base,
        "service": "print-agent-rust"
    }))
}

#[derive(Deserialize)]
struct TestPrintBody {
    #[serde(default)]
    printer_name: Option<String>,
}

async fn test_print(
    State(state): State<AppState>,
    Json(body): Json<TestPrintBody>,
) -> Result<Json<Value>, ApiError> {
    let pdf = print_job::test_page_pdf(state.port);
    let printer = body.printer_name;
    let printer_out = printer.clone().unwrap_or_default();
    tokio::task::spawn_blocking(move || print_job::print_pdf_bytes(&pdf, printer.as_deref()))
        .await
        .map_err(|_| api_err("spawn"))?
        .map_err(api_err)?;
    Ok(Json(json!({ "success": true, "printer": printer_out })))
}

async fn printers() -> Result<Json<Value>, ApiError> {
    let (printers, default_printer) = print_job::list_printers().map_err(api_err)?;
    logger::info(&format!(
        "list printers ok: count={}, default={}",
        printers.len(),
        default_printer
    ));
    Ok(Json(json!({
        "printers": printers,
        "defaultPrinter": default_printer
    })))
}

#[derive(Deserialize)]
struct PrintPdfJson {
    pdf_base64: String,
    #[serde(default)]
    printer_name: Option<String>,
}

async fn print_pdf(
    Query(q): Query<PrinterQuery>,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Json<Value>, ApiError> {
    let ct = headers
        .get(CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .unwrap_or("")
        .to_lowercase();

    let printer_q = q.printer.clone();

    if ct.starts_with("application/pdf") {
        let data = body.to_vec();
        let printer = printer_q.clone();
        tokio::task::spawn_blocking(move || print_job::print_pdf_bytes(&data, printer.as_deref()))
            .await
            .map_err(|_| api_err("spawn"))?
            .map_err(api_err)?;
        return Ok(Json(json!({ "success": true })));
    }

    let req: PrintPdfJson = serde_json::from_slice(&body)
        .map_err(|e| ApiError::new(StatusCode::BAD_REQUEST, e.to_string()))?;
    let raw = general_purpose::STANDARD
        .decode(req.pdf_base64.trim())
        .map_err(|_| ApiError::new(StatusCode::BAD_REQUEST, "invalid pdf_base64"))?;
    if raw.is_empty() {
        return Err(ApiError::new(
            StatusCode::BAD_REQUEST,
            "empty pdf_base64",
        ));
    }
    let printer = req.printer_name.or(printer_q);
    tokio::task::spawn_blocking(move || print_job::print_pdf_bytes(&raw, printer.as_deref()))
        .await
        .map_err(|_| api_err("spawn"))?
        .map_err(api_err)?;
    Ok(Json(json!({ "success": true })))
}

#[derive(Deserialize)]
struct FetchBody {
    url: String,
    #[serde(default)]
    method: Option<String>,
    #[serde(default)]
    headers: HashMap<String, String>,
    #[serde(default)]
    json_body: Option<Value>,
    #[serde(default)]
    printer_name: Option<String>,
}

async fn fetch_and_print(
    State(state): State<AppState>,
    Json(body): Json<FetchBody>,
) -> Result<Json<Value>, ApiError> {
    let printer_label = body.printer_name.clone();
    let mut target = body.url.trim().to_string();
    if target.is_empty() {
        return Err(ApiError::new(StatusCode::BAD_REQUEST, "url required"));
    }
    if !target.starts_with("http://") && !target.starts_with("https://") {
        let base = state.backend_base.trim_end_matches('/');
        if base.is_empty() {
            return Err(ApiError::new(
                StatusCode::BAD_REQUEST,
                "relative url requires PRINT_AGENT_BACKEND",
            ));
        }
        target = format!("{}/{}", base, target.trim_start_matches('/'));
    }

    let method = body
        .method
        .as_deref()
        .map(|s| s.to_uppercase())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "POST".into());

    let mut req = state
        .client
        .request(
            method
                .parse()
                .map_err(|_| ApiError::new(StatusCode::BAD_REQUEST, "bad method"))?,
            &target,
        )
        .timeout(std::time::Duration::from_secs(120));

    if let Some(j) = body.json_body {
        req = req.json(&j);
    }

    for (k, v) in body.headers {
        if k.eq_ignore_ascii_case("host") {
            continue;
        }
        req = req.header(k, v);
    }

    let resp = req
        .send()
        .await
        .map_err(|e| ApiError::new(StatusCode::BAD_GATEWAY, e.to_string()))?;
    if !resp.status().is_success() {
        let status = resp.status();
        let txt = resp.text().await.unwrap_or_default();
        logger::warn(&format!("upstream status={} body={}", status, txt));
        return Err(ApiError::new(
            StatusCode::BAD_GATEWAY,
            format!("upstream {}: {}", status, txt),
        ));
    }
    let mut pdf = resp
        .bytes()
        .await
        .map_err(|e| ApiError::new(StatusCode::BAD_GATEWAY, e.to_string()))?;
    if pdf.len() < 4 || &pdf[..4] != b"%PDF" {
        if let Some(decoded) = try_decode_json_pdf_bytes(&pdf) {
            pdf = decoded.into();
            logger::info("upstream payload converted from json-bytes to pdf");
        } else {
            logger::warn("upstream payload not pdf and decode failed");
            return Err(ApiError::new(
                StatusCode::BAD_GATEWAY,
                "upstream response is not pdf",
            ));
        }
    }
    if pdf.len() < 4 || &pdf[..4] != b"%PDF" {
        return Err(ApiError::new(
            StatusCode::BAD_GATEWAY,
            "decoded upstream payload is not pdf",
        ));
    }

    let printer = body.printer_name;
    tokio::task::spawn_blocking(move || print_job::print_pdf_bytes(&pdf, printer.as_deref()))
        .await
        .map_err(|_| api_err("spawn"))?
        .map_err(api_err)?;
    logger::info("print submitted successfully");

    Ok(Json(json!({
        "success": true,
        "printer": printer_label.unwrap_or_default()
    })))
}

fn try_decode_json_pdf_bytes(raw: &[u8]) -> Option<Vec<u8>> {
    if let Ok(arr) = serde_json::from_slice::<Vec<u8>>(raw) {
        return Some(arr);
    }
    let val = serde_json::from_slice::<Value>(raw).ok()?;
    let obj = val.as_object()?;
    let mut ordered = BTreeMap::<usize, u8>::new();
    for (k, v) in obj {
        let idx = k.parse::<usize>().ok()?;
        let b = v.as_u64().and_then(|n| u8::try_from(n).ok())?;
        ordered.insert(idx, b);
    }
    if ordered.is_empty() {
        return None;
    }
    let mut out = Vec::with_capacity(ordered.len());
    for (_, b) in ordered {
        out.push(b);
    }
    Some(out)
}

struct ApiError {
    code: StatusCode,
    msg: String,
}

impl ApiError {
    fn new(code: StatusCode, msg: impl Into<String>) -> Self {
        Self {
            code,
            msg: msg.into(),
        }
    }
}

fn api_err(msg: impl Into<String>) -> ApiError {
    let m: String = msg.into();
    logger::error(&m);
    ApiError::new(StatusCode::INTERNAL_SERVER_ERROR, m)
}

impl IntoResponse for ApiError {
    fn into_response(self) -> Response {
        logger::warn(&format!("api error code={} msg={}", self.code, self.msg));
        let body = Json(json!({
            "error": self.msg,
            "errorCode": self.code.as_u16()
        }));
        (self.code, body).into_response()
    }
}
