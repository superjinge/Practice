//go:build !windows

package printjob

import (
	"os/exec"
	"strings"
)

// ListPrinters returns CUPS printer names (macOS / Linux).
func ListPrinters() ([]string, string, error) {
	out, err := exec.Command("sh", "-c", "lpstat -a 2>/dev/null | sed -E 's/(正在接受请求.*|accepting requests since.*)$//' | sed 's/[[:space:]]*$//'").CombinedOutput()
	if err != nil {
		return nil, "", err
	}
	var names []string
	seen := map[string]struct{}{}
	for _, line := range strings.Split(string(out), "\n") {
		name := strings.TrimSpace(line)
		if name == "" {
			continue
		}
		if _, ok := seen[name]; ok {
			continue
		}
		seen[name] = struct{}{}
		names = append(names, name)
	}
	def := ""
	if b, err := exec.Command("sh", "-c", "lpstat -d 2>/dev/null | sed -E 's/.*[:：]//' | sed 's/[[:space:]]*$//'").CombinedOutput(); err == nil {
		def = strings.TrimSpace(string(b))
	}
	return names, def, nil
}
