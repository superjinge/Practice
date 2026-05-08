//go:build windows

package printjob

import (
	"encoding/base64"
	"bytes"
	"context"
	"encoding/json"
	"os/exec"
	"strings"
	"syscall"
	"time"
	"unicode/utf16"
	"unicode/utf8"
)

// ListPrinters uses PowerShell Get-Printer (Windows 8+).
func ListPrinters() ([]string, string, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	raw, err := queryPrintersJSON(ctx)
	if err != nil {
		return nil, "", err
	}
	if raw == "" {
		return []string{}, "", nil
	}
	var def string
	var names []string
	if raw[0] == '[' {
		var arr []struct {
			Name      string `json:"Name"`
			IsDefault bool   `json:"IsDefault"`
			Default   bool   `json:"Default"`
		}
		if err := json.Unmarshal([]byte(raw), &arr); err != nil {
			return nil, "", err
		}
		for _, p := range arr {
			if p.Name != "" {
				names = append(names, p.Name)
			}
			if p.IsDefault || p.Default {
				def = p.Name
			}
		}
		return names, def, nil
	}
	var one struct {
		Name      string `json:"Name"`
		IsDefault bool   `json:"IsDefault"`
		Default   bool   `json:"Default"`
	}
	if err := json.Unmarshal([]byte(raw), &one); err != nil {
		return nil, "", err
	}
	if one.Name != "" {
		names = append(names, one.Name)
	}
	if one.IsDefault || one.Default {
		def = one.Name
	}
	return names, def, nil
}

func queryPrintersJSON(ctx context.Context) (string, error) {
	scripts := []string{
		"$ErrorActionPreference='Stop';$json = Get-CimInstance Win32_Printer | Select-Object Name,Default | ConvertTo-Json -Compress -Depth 3; [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($json))",
		"$ErrorActionPreference='Stop';$json = Get-Printer | Select-Object Name,IsDefault | ConvertTo-Json -Compress -Depth 3; [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($json))",
	}
	var lastErr error
	for _, script := range scripts {
		cmd := exec.CommandContext(
			ctx,
			"powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command",
			script,
		)
		cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
		out, err := cmd.CombinedOutput()
		if err != nil {
			lastErr = err
			continue
		}
		b64 := strings.TrimSpace(decodePowerShellOutput(out))
		if b64 == "" {
			continue
		}
		decoded, err := base64.StdEncoding.DecodeString(b64)
		if err != nil {
			lastErr = err
			continue
		}
		raw := strings.TrimSpace(string(decoded))
		if raw != "" {
			return raw, nil
		}
	}
	if lastErr != nil {
		return "", lastErr
	}
	return "", nil
}

func decodePowerShellOutput(out []byte) string {
	trimmed := bytes.TrimSpace(out)
	if len(trimmed) >= 2 {
		// UTF-16 LE BOM
		if trimmed[0] == 0xFF && trimmed[1] == 0xFE {
			return decodeUTF16LE(trimmed[2:])
		}
		// UTF-16 BE BOM
		if trimmed[0] == 0xFE && trimmed[1] == 0xFF {
			return decodeUTF16BE(trimmed[2:])
		}
	}
	// Heuristic: UTF-16LE often has a lot of NUL bytes on odd positions.
	if looksLikeUTF16LE(trimmed) {
		return decodeUTF16LE(trimmed)
	}
	if utf8.Valid(trimmed) {
		return string(trimmed)
	}
	// Fallback: keep best-effort conversion.
	return string(trimmed)
}

func looksLikeUTF16LE(b []byte) bool {
	if len(b) < 4 {
		return false
	}
	nulls := 0
	samples := 0
	for i := 1; i < len(b); i += 2 {
		samples++
		if b[i] == 0x00 {
			nulls++
		}
	}
	return samples > 0 && nulls*100/samples > 40
}

func decodeUTF16LE(b []byte) string {
	if len(b)%2 == 1 {
		b = b[:len(b)-1]
	}
	u16 := make([]uint16, 0, len(b)/2)
	for i := 0; i+1 < len(b); i += 2 {
		u16 = append(u16, uint16(b[i])|uint16(b[i+1])<<8)
	}
	return string(utf16.Decode(u16))
}

func decodeUTF16BE(b []byte) string {
	if len(b)%2 == 1 {
		b = b[:len(b)-1]
	}
	u16 := make([]uint16, 0, len(b)/2)
	for i := 0; i+1 < len(b); i += 2 {
		u16 = append(u16, uint16(b[i])<<8|uint16(b[i+1]))
	}
	return string(utf16.Decode(u16))
}
