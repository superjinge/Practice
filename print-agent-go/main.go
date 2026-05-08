package main

import (
	"context"
	"io"
	"log"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"github.com/example/print-agent-go/internal/server"
	"github.com/example/print-agent-go/internal/trayicon"
	"github.com/getlantern/systray"
)

func main() {
	setupLogging()
	if noTrayMode() {
		runServerOnly()
		return
	}
	systray.Run(onReady, onExit)
}

func setupLogging() {
	log.SetFlags(log.LstdFlags | log.Lmicroseconds)
	exe, err := os.Executable()
	if err != nil {
		log.Printf("resolve executable path failed: %v", err)
		return
	}
	base := filepath.Dir(exe)
	logDir := filepath.Join(base, "logs")
	if err := os.MkdirAll(logDir, 0o755); err != nil {
		log.Printf("create log dir failed: %v", err)
		return
	}
	logFile := filepath.Join(logDir, "go-agent.log")
	f, err := os.OpenFile(logFile, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		log.Printf("open log file failed: %v", err)
		return
	}
	log.SetOutput(io.MultiWriter(f, os.Stdout))
	log.Printf("log initialized at %s", logFile)
	log.Printf("startup time: %s", time.Now().Format(time.RFC3339))
}

var (
	cancel context.CancelFunc
	port   int
)

func onReady() {
	port, backend := readConfig()

	ctx, c := context.WithCancel(context.Background())
	cancel = c

	go func() {
		if err := server.Start(ctx, server.Options{Port: port, BackendBase: backend}); err != nil {
			log.Printf("http server stopped: %v", err)
		}
	}()

	systray.SetTitle("打印代理")
	systray.SetTooltip("打印代理 · 127.0.0.1:" + strconv.Itoa(port))
	if icon := trayicon.Icon(); len(icon) > 0 {
		systray.SetIcon(icon)
	}
	mQuit := systray.AddMenuItem("退出", "退出打印代理")
	go func() {
		<-mQuit.ClickedCh
		systray.Quit()
	}()
}

func onExit() {
	if cancel != nil {
		cancel()
	}
}

func noTrayMode() bool {
	v := strings.ToLower(strings.TrimSpace(os.Getenv("PRINT_AGENT_NO_TRAY")))
	return v == "1" || v == "true" || v == "yes" || v == "on"
}

func readConfig() (int, string) {
	p := strings.TrimSpace(os.Getenv("PRINT_AGENT_PORT"))
	if p == "" {
		p = "17890"
	}
	port, err := strconv.Atoi(p)
	if err != nil || port <= 0 || port > 65535 {
		log.Fatalf("invalid PRINT_AGENT_PORT: %q", p)
	}

	backend := strings.TrimSpace(os.Getenv("PRINT_AGENT_BACKEND"))
	if backend == "" {
		backend = "http://127.0.0.1:8080"
	}
	return port, backend
}

func runServerOnly() {
	port, backend := readConfig()
	log.Printf("PRINT_AGENT_NO_TRAY enabled, starting server only on 127.0.0.1:%d", port)
	if err := server.Start(context.Background(), server.Options{Port: port, BackendBase: backend}); err != nil {
		log.Fatalf("server stopped: %v", err)
	}
}
