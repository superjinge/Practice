//go:build windows

package printjob

import (
	"fmt"
	"io"
	"log"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"
)

// PrintPDF on Windows resolves SumatraPDF in this order:
// 1) PRINT_AGENT_SUMATRA env
// 2) beside executable: ./SumatraPDF/SumatraPDF.exe
// 3) beside executable: ./SumatraPDF.exe
// 4) PATH lookup: SumatraPDF.exe
//
//	SumatraPDF.exe -print-to "Printer Name" -silent file.pdf
func PrintPDF(path string, printerName string) error {
	sumatra, err := resolveSumatra()
	if err != nil {
		log.Printf("[print] resolve sumatra failed: %v", err)
		return err
	}
	log.Printf("[print] sumatra=%s printer=%s", sumatra, printerName)
	staged, cleanup, err := stagePDFForSumatra(path)
	if err == nil {
		path = staged
		defer cleanup()
		log.Printf("[print] staged pdf=%s", path)
	}
	// Sumatra portable variants across versions may not support -silent consistently.
	// Use print-to / print-to-default as primary, file path as last arg.
	args := []string{path}
	if printerName != "" {
		args = append([]string{"-print-to", printerName}, args...)
	} else {
		args = append([]string{"-print-to-default"}, args...)
	}
	cmd := exec.Command(sumatra, args...)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	out, err := cmd.CombinedOutput()
	if err != nil {
		msg := strings.TrimSpace(string(out))
		if msg == "" {
			msg = err.Error()
		}
		log.Printf("[print] sumatra failed: %s", msg)
		return fmt.Errorf("sumatra: %s", msg)
	}
	log.Printf("[print] sumatra print submitted successfully")
	return nil
}

func stagePDFForSumatra(src string) (string, func(), error) {
	f, err := os.Open(src)
	if err != nil {
		return "", func() {}, err
	}
	defer f.Close()

	spoolDir := filepath.Join(os.TempDir(), "print-agent-spool")
	_ = os.MkdirAll(spoolDir, 0o755)
	dst := filepath.Join(spoolDir, fmt.Sprintf("print-%d.pdf", time.Now().UnixNano()))
	out, err := os.Create(dst)
	if err != nil {
		return "", func() {}, err
	}
	if _, err := io.Copy(out, f); err != nil {
		_ = out.Close()
		_ = os.Remove(dst)
		return "", func() {}, err
	}
	if err := out.Close(); err != nil {
		_ = os.Remove(dst)
		return "", func() {}, err
	}
	cleanup := func() {
		go func(p string) {
			time.Sleep(2 * time.Minute)
			_ = os.Remove(p)
		}(dst)
	}
	return dst, cleanup, nil
}

func resolveSumatra() (string, error) {
	tried := make([]string, 0, 8)
	try := func(p string) (string, bool) {
		p = strings.TrimSpace(p)
		if p == "" {
			return "", false
		}
		tried = append(tried, p)
		if _, err := os.Stat(p); err == nil {
			return p, true
		}
		return "", false
	}

	if env := strings.TrimSpace(os.Getenv("PRINT_AGENT_SUMATRA")); env != "" {
		if p, ok := try(env); ok {
			return p, nil
		}
	}
	if exe, err := os.Executable(); err == nil {
		dir := filepath.Dir(exe)
		isARM := strings.Contains(strings.ToLower(os.Getenv("PROCESSOR_ARCHITECTURE")), "arm") ||
			strings.Contains(strings.ToLower(os.Getenv("PROCESSOR_ARCHITEW6432")), "arm")
		candidates := []string{}
		if isARM {
			candidates = append(candidates,
				filepath.Join(dir, "SumatraPDF", "SumatraPDF-arm64.exe"),
			)
		} else {
			candidates = append(candidates,
				filepath.Join(dir, "SumatraPDF", "SumatraPDF-x64.exe"),
			)
		}
		candidates = append(candidates,
			filepath.Join(dir, "SumatraPDF", "SumatraPDF.exe"),
			filepath.Join(dir, "SumatraPDF.exe"),
		)
		if matches, _ := filepath.Glob(filepath.Join(dir, "SumatraPDF", "*Sumatra*.exe")); len(matches) > 0 {
			candidates = append(candidates, matches...)
		}
		for _, c := range candidates {
			if p, ok := try(c); ok {
				return p, nil
			}
		}
	}
	commonRoots := []string{
		os.Getenv("ProgramFiles"),
		os.Getenv("ProgramFiles(x86)"),
	}
	for _, root := range commonRoots {
		if root == "" {
			continue
		}
		candidates := []string{
			filepath.Join(root, "SumatraPDF", "SumatraPDF.exe"),
			filepath.Join(root, "SumatraPDF.exe"),
		}
		for _, c := range candidates {
			if p, ok := try(c); ok {
				return p, nil
			}
		}
	}
	if p, err := exec.LookPath("SumatraPDF.exe"); err == nil {
		return p, nil
	}
	return "", fmt.Errorf("Windows 静默打印未找到 SumatraPDF.exe。已尝试: %s。请内置到程序目录（SumatraPDF/SumatraPDF.exe）或设置 PRINT_AGENT_SUMATRA", strings.Join(tried, "; "))
}

func RuntimeReadiness() error {
	_, err := resolveSumatra()
	return err
}
