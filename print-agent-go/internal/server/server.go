package server

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"sort"
	"strconv"
	"strings"
	"time"

	"github.com/example/print-agent-go/internal/buildinfo"
	"github.com/example/print-agent-go/internal/printjob"
	"github.com/example/print-agent-go/internal/testpdf"
)

// Options for the local HTTP server.
type Options struct {
	Port        int
	BackendBase string // optional default for relative URLs in fetch-and-print
}

// Start listens on 127.0.0.1:port until ctx is cancelled.
func Start(ctx context.Context, opt Options) error {
	log.Printf("[server] starting on 127.0.0.1:%d backend=%s", opt.Port, opt.BackendBase)
	mux := http.NewServeMux()
	mux.HandleFunc("/health", cors(JSONHandler(health)))
	mux.HandleFunc("/ready", cors(JSONHandler(ready)))
	mux.HandleFunc("/printers", cors(JSONHandler(printers)))
	mux.HandleFunc("/v1/print-pdf", cors(printPDFHandler))
	mux.HandleFunc("/v1/fetch-and-print", cors(fetchAndPrintHandler(opt)))
	mux.HandleFunc("/ui", cors(servePanel))
	mux.HandleFunc("/v1/runtime-config", cors(JSONHandler(runtimeConfigHandler(opt))))
	mux.HandleFunc("/v1/test-print", cors(testPrintHandler(opt)))

	addr := "127.0.0.1:" + strconv.Itoa(opt.Port)
	srv := &http.Server{
		Addr:              addr,
		Handler:           mux,
		ReadHeaderTimeout: 10 * time.Second,
	}

	errCh := make(chan error, 1)
	go func() {
		if err := srv.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			errCh <- err
		}
	}()

	select {
	case <-ctx.Done():
		shCtx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
		defer cancel()
		return srv.Shutdown(shCtx)
	case err := <-errCh:
		return err
	}
}

func cors(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Access-Control-Allow-Origin", "*")
		w.Header().Set("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
		w.Header().Set("Access-Control-Allow-Headers", "Content-Type, Authorization")
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}
		next(w, r)
	}
}

func JSONHandler(fn func(http.ResponseWriter, *http.Request)) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		fn(w, r)
	}
}

func servePanel(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	_, _ = w.Write(panelHTML)
}

func runtimeConfigHandler(opt Options) func(http.ResponseWriter, *http.Request) {
	return func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet {
			http.Error(w, `{"error":"method not allowed"}`, http.StatusMethodNotAllowed)
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"port":        opt.Port,
			"backendBase": opt.BackendBase,
			"service":     "print-agent-go",
		})
	}
}

type testPrintBody struct {
	PrinterName string `json:"printer_name"`
}

func testPrintHandler(opt Options) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		if r.Method != http.MethodPost {
			writeErr(w, http.StatusMethodNotAllowed, "method not allowed")
			return
		}
		var body testPrintBody
		_ = json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&body)
		raw := testpdf.OnePage("Print Agent Test Page", opt.Port)
		if err := printPDFBytes(raw, body.PrinterName); err != nil {
			writeErr(w, http.StatusInternalServerError, err.Error())
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "printer": body.PrinterName})
	}
}

func health(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, `{"error":"method not allowed"}`, http.StatusMethodNotAllowed)
		return
	}
	_ = json.NewEncoder(w).Encode(map[string]any{
		"ok":      true,
		"service": "print-agent-go",
		"version": buildinfo.Version,
	})
}

func ready(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, `{"error":"method not allowed"}`, http.StatusMethodNotAllowed)
		return
	}
	checks := make([]map[string]any, 0, 2)
	ok := true

	if err := printjob.RuntimeReadiness(); err != nil {
		ok = false
		checks = append(checks, map[string]any{
			"name":    "print-runtime",
			"ok":      false,
			"message": err.Error(),
		})
	} else {
		checks = append(checks, map[string]any{
			"name":    "print-runtime",
			"ok":      true,
			"message": "runtime ready",
		})
	}

	if list, def, err := printjob.ListPrinters(); err != nil {
		ok = false
		checks = append(checks, map[string]any{
			"name":    "printers",
			"ok":      false,
			"message": err.Error(),
		})
	} else {
		checks = append(checks, map[string]any{
			"name":           "printers",
			"ok":             true,
			"count":          len(list),
			"defaultPrinter": def,
		})
	}

	if !ok {
		w.WriteHeader(http.StatusServiceUnavailable)
	}
	_ = json.NewEncoder(w).Encode(map[string]any{
		"ok":      ok,
		"service": "print-agent-go",
		"version": buildinfo.Version,
		"checks":  checks,
	})
}

func printers(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet {
		http.Error(w, `{"error":"method not allowed"}`, http.StatusMethodNotAllowed)
		return
	}
	list, def, err := printjob.ListPrinters()
	if err != nil {
		log.Printf("[server] list printers failed: %v", err)
		writeErr(w, http.StatusInternalServerError, err.Error())
		return
	}
	log.Printf("[server] list printers ok: count=%d default=%s", len(list), def)
	_ = json.NewEncoder(w).Encode(map[string]any{
		"printers":       list,
		"defaultPrinter": def,
	})
}

type printPDFBody struct {
	PDFBase64   string `json:"pdf_base64"`
	PrinterName string `json:"printer_name"`
}

func printPDFHandler(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeErr(w, http.StatusMethodNotAllowed, "method not allowed")
		return
	}
	ct := strings.ToLower(r.Header.Get("Content-Type"))
	if strings.HasPrefix(ct, "application/pdf") {
		if err := printPDFStream(r.Body, r.URL.Query().Get("printer")); err != nil {
			writeErr(w, http.StatusBadRequest, err.Error())
			return
		}
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true})
		return
	}

	var body printPDFBody
	if err := json.NewDecoder(io.LimitReader(r.Body, 64<<20)).Decode(&body); err != nil {
		writeErr(w, http.StatusBadRequest, "invalid json")
		return
	}
	raw, err := base64.StdEncoding.DecodeString(body.PDFBase64)
	if err != nil || len(raw) == 0 {
		writeErr(w, http.StatusBadRequest, "invalid pdf_base64")
		return
	}
	if err := printPDFBytes(raw, body.PrinterName); err != nil {
		writeErr(w, http.StatusInternalServerError, err.Error())
		return
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_ = json.NewEncoder(w).Encode(map[string]any{"success": true})
}

func printPDFStream(rc io.ReadCloser, printer string) error {
	defer rc.Close()
	data, err := io.ReadAll(io.LimitReader(rc, 64<<20))
	if err != nil {
		return err
	}
	return printPDFBytes(data, printer)
}

func printPDFBytes(data []byte, printer string) error {
	f, err := os.CreateTemp("", "print-agent-*.pdf")
	if err != nil {
		return err
	}
	path := f.Name()
	defer os.Remove(path)
	if _, err := f.Write(data); err != nil {
		_ = f.Close()
		return err
	}
	if err := f.Close(); err != nil {
		return err
	}
	return printjob.PrintPDF(path, printer)
}

type fetchAndPrintBody struct {
	URL         string            `json:"url"`
	Method      string            `json:"method"`
	Headers     map[string]string `json:"headers"`
	JSONBody    json.RawMessage   `json:"json_body"`
	PrinterName string            `json:"printer_name"`
}

func fetchAndPrintHandler(opt Options) http.HandlerFunc {
	client := &http.Client{Timeout: 120 * time.Second}
	return func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		if r.Method != http.MethodPost {
			writeErr(w, http.StatusMethodNotAllowed, "method not allowed")
			return
		}
		var body fetchAndPrintBody
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&body); err != nil {
			writeErr(w, http.StatusBadRequest, "invalid json")
			return
		}
		target := strings.TrimSpace(body.URL)
		if target == "" {
			writeErr(w, http.StatusBadRequest, "url required")
			return
		}
		if !strings.HasPrefix(target, "http://") && !strings.HasPrefix(target, "https://") {
			base := strings.TrimRight(opt.BackendBase, "/")
			if base == "" {
				writeErr(w, http.StatusBadRequest, "relative url requires PRINT_AGENT_BACKEND")
				return
			}
			target = base + "/" + strings.TrimLeft(target, "/")
		}
		method := strings.ToUpper(strings.TrimSpace(body.Method))
		if method == "" {
			method = http.MethodPost
		}
		var reqBody io.Reader
		if len(body.JSONBody) > 0 {
			reqBody = bytes.NewReader(body.JSONBody)
		}
		req, err := http.NewRequestWithContext(r.Context(), method, target, reqBody)
		if err != nil {
			writeErr(w, http.StatusBadRequest, err.Error())
			return
		}
		if len(body.JSONBody) > 0 {
			req.Header.Set("Content-Type", "application/json")
		}
		for k, v := range body.Headers {
			if strings.EqualFold(k, "host") {
				continue
			}
			req.Header.Set(k, v)
		}
		resp, err := client.Do(req)
		if err != nil {
			log.Printf("[server] fetch upstream failed: %v", err)
			writeErr(w, http.StatusBadGateway, err.Error())
			return
		}
		defer resp.Body.Close()
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			b, _ := io.ReadAll(io.LimitReader(resp.Body, 8192))
			log.Printf("[server] upstream bad status=%d", resp.StatusCode)
			writeErr(w, http.StatusBadGateway, fmt.Sprintf("upstream %d: %s", resp.StatusCode, string(b)))
			return
		}
		pdf, err := io.ReadAll(io.LimitReader(resp.Body, 64<<20))
		if err != nil {
			writeErr(w, http.StatusBadGateway, err.Error())
			return
		}
		pdf, err = normalizePDFPayload(pdf)
		if err != nil {
			ct := strings.ToLower(resp.Header.Get("Content-Type"))
			log.Printf("[server] normalize pdf failed ct=%s bytes=%d", ct, len(pdf))
			writeErr(w, http.StatusBadGateway, fmt.Sprintf("upstream response is not pdf (ct=%s)", ct))
			return
		}
		if err := printPDFBytes(pdf, body.PrinterName); err != nil {
			log.Printf("[server] printPDFBytes failed: %v", err)
			writeErr(w, http.StatusInternalServerError, err.Error())
			return
		}
		log.Printf("[server] print submitted printer=%s bytes=%d", body.PrinterName, len(pdf))
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "printer": body.PrinterName})
	}
}

func writeErr(w http.ResponseWriter, code int, msg string) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(map[string]any{
		"error":     msg,
		"errorCode": code,
	})
}

func normalizePDFPayload(raw []byte) ([]byte, error) {
	if len(raw) >= 4 && string(raw[:4]) == "%PDF" {
		return raw, nil
	}
	if decoded, ok := decodeJSONPDFBytes(raw); ok && len(decoded) >= 4 && string(decoded[:4]) == "%PDF" {
		return decoded, nil
	}
	return nil, fmt.Errorf("not pdf")
}

func decodeJSONPDFBytes(raw []byte) ([]byte, bool) {
	// case 1: JSON array of bytes: [37,80,68,70,...]
	var arr []byte
	if err := json.Unmarshal(raw, &arr); err == nil && len(arr) > 0 {
		return arr, true
	}
	// case 2: JSON object of indexed bytes: {"0":37,"1":80,...}
	var obj map[string]uint16
	if err := json.Unmarshal(raw, &obj); err != nil || len(obj) == 0 {
		return nil, false
	}
	type kv struct {
		i int
		b byte
	}
	kvs := make([]kv, 0, len(obj))
	for k, v := range obj {
		i, err := strconv.Atoi(k)
		if err != nil || i < 0 || v > 255 {
			return nil, false
		}
		kvs = append(kvs, kv{i: i, b: byte(v)})
	}
	sort.Slice(kvs, func(i, j int) bool { return kvs[i].i < kvs[j].i })
	out := make([]byte, 0, len(kvs))
	for _, item := range kvs {
		out = append(out, item.b)
	}
	return out, true
}
