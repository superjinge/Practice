package main

import (
	"context"
	"fmt"
	"io"
	"log"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"

	"github.com/example/print-agent-go/internal/printjob"
	"github.com/example/print-agent-go/internal/server"
	"github.com/example/print-agent-go/internal/testpdf"
	"github.com/example/print-agent-go/internal/trayicon"
	"github.com/getlantern/systray"
)

func main() {
	setupLogging()
	p, _ := readConfig()
	if err := ensurePortAvailable(p); err != nil {
		log.Printf("startup blocked: %v", err)
		notifyStartupError(err.Error())
		return
	}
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
	mStatus := systray.AddMenuItem("状态：运行中 (127.0.0.1:"+strconv.Itoa(port)+")", "当前服务状态")
	mStatus.Disable()
	mPanel := systray.AddMenuItem("诊断面板", "打开内置诊断页面")
	mLogs := systray.AddMenuItem("查看日志", "打开日志文件位置")
	mTest := systray.AddMenuItem("测试打印", "打印一页测试页")
	mRestart := systray.AddMenuItem("重启服务", "重启打印代理")
	mQuit := systray.AddMenuItem("退出", "退出打印代理")
	go func() {
		for {
			select {
			case <-mPanel.ClickedCh:
				if err := openDiagnosticPanel(port); err != nil {
					log.Printf("open diagnostic panel failed: %v", err)
				}
			case <-mLogs.ClickedCh:
				if err := openInFileManager(logFilePath()); err != nil {
					log.Printf("open logs failed: %v", err)
				}
			case <-mTest.ClickedCh:
				if err := printTestPage(port); err != nil {
					log.Printf("test print failed: %v", err)
				} else {
					log.Printf("test print submitted")
				}
			case <-mRestart.ClickedCh:
				if err := restartSelf(); err != nil {
					log.Printf("restart service failed: %v", err)
				} else {
					systray.Quit()
					return
				}
			case <-mQuit.ClickedCh:
				systray.Quit()
				return
			}
		}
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

func openDiagnosticPanel(hostPort int) error {
	url := fmt.Sprintf("http://127.0.0.1:%d/ui", hostPort)
	switch runtime.GOOS {
	case "windows":
		return exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start()
	case "darwin":
		return exec.Command("open", url).Start()
	case "linux":
		return exec.Command("xdg-open", url).Start()
	default:
		return fmt.Errorf("unsupported platform")
	}
}

func openInFileManager(target string) error {
	switch runtime.GOOS {
	case "windows":
		cmd := exec.Command("explorer", "/select,", target)
		return cmd.Start()
	case "darwin":
		return exec.Command("open", "-R", target).Start()
	case "linux":
		return exec.Command("xdg-open", filepath.Dir(target)).Start()
	default:
		return fmt.Errorf("unsupported platform")
	}
}

func restartSelf() error {
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	cmd := exec.Command(exe, os.Args[1:]...)
	return cmd.Start()
}

func logFilePath() string {
	exe, err := os.Executable()
	if err != nil {
		return filepath.Join(".", "logs", "go-agent.log")
	}
	return filepath.Join(filepath.Dir(exe), "logs", "go-agent.log")
}

func printTestPage(localPort int) error {
	file, err := os.CreateTemp("", "go-agent-test-*.pdf")
	if err != nil {
		return err
	}
	path := file.Name()
	defer os.Remove(path)
	defer file.Close()

	pdf := testpdf.OnePage("Print Agent Test Page", localPort)
	if _, err := file.Write(pdf); err != nil {
		return err
	}
	if err := file.Close(); err != nil {
		return err
	}
	return printjob.PrintPDF(path, "")
}

func ensurePortAvailable(p int) error {
	ln, err := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(p))
	if err != nil {
		return fmt.Errorf("端口 %d 已被占用，请先关闭旧实例后重试", p)
	}
	_ = ln.Close()
	return nil
}

func notifyStartupError(msg string) {
	if runtime.GOOS != "darwin" {
		return
	}
	script := fmt.Sprintf(
		`display alert "Go Print Agent 启动失败" message "%s" as critical`,
		strings.NewReplacer(`\`, `\\`, `"`, `\"`).Replace(msg),
	)
	_ = exec.Command("osascript", "-e", script).Start()
}
