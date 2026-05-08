package main

import (
	"context"
	"fmt"
	"io"
	"log"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"

	"github.com/example/print-agent-go/internal/printjob"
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
	mStatus := systray.AddMenuItem("状态：运行中 (127.0.0.1:"+strconv.Itoa(port)+")", "当前服务状态")
	mStatus.Disable()
	mPrinter := systray.AddMenuItem("打印机管理", "打开系统打印机管理")
	mLogs := systray.AddMenuItem("查看日志", "打开日志文件位置")
	mTest := systray.AddMenuItem("测试打印", "打印一页测试页")
	mRestart := systray.AddMenuItem("重启服务", "重启打印代理")
	mQuit := systray.AddMenuItem("退出", "退出打印代理")
	go func() {
		for {
			select {
			case <-mPrinter.ClickedCh:
				if err := openPrinterManagement(); err != nil {
					log.Printf("open printer manage failed: %v", err)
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

func openPrinterManagement() error {
	switch runtime.GOOS {
	case "windows":
		return exec.Command("control", "printers").Start()
	case "darwin":
		return exec.Command("open", "x-apple.systempreferences:com.apple.preference.printers").Start()
	case "linux":
		return exec.Command("xdg-open", "settings://printers").Start()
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

	content := fmt.Sprintf("Print Agent Test Page\\nLocalhost API: 127.0.0.1:%d", localPort)
	pdf := buildSimplePDF(content)
	if _, err := file.Write(pdf); err != nil {
		return err
	}
	if err := file.Close(); err != nil {
		return err
	}
	return printjob.PrintPDF(path, "")
}

func buildSimplePDF(line string) []byte {
	esc := strings.NewReplacer("\\", "\\\\", "(", "\\(", ")", "\\)").Replace(line)
	stream := "BT\n/F1 20 Tf\n36 780 Td\n(" + esc + ") Tj\nET\n"
	obj1 := "<< /Type /Catalog /Pages 2 0 R >>"
	obj2 := "<< /Type /Pages /Kids [3 0 R] /Count 1 >>"
	obj3 := "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>"
	obj4 := fmt.Sprintf("<< /Length %d >>\nstream\n%sendstream", len(stream), stream)
	obj5 := "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
	objects := []string{obj1, obj2, obj3, obj4, obj5}

	out := []byte("%PDF-1.4\n")
	offsets := []int{0}
	for i, obj := range objects {
		offsets = append(offsets, len(out))
		out = append(out, []byte(fmt.Sprintf("%d 0 obj\n%s\nendobj\n", i+1, obj))...)
	}
	startXref := len(out)
	out = append(out, []byte(fmt.Sprintf("xref\n0 %d\n", len(objects)+1))...)
	out = append(out, []byte("0000000000 65535 f \n")...)
	for _, off := range offsets[1:] {
		out = append(out, []byte(fmt.Sprintf("%010d 00000 n \n", off))...)
	}
	out = append(out, []byte(fmt.Sprintf("trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n", len(objects)+1, startXref))...)
	return out
}
