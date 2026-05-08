//go:build !windows

package printjob

import (
	"fmt"
	"os"
	"os/exec"
)

// PrintPDF sends a PDF file to CUPS via lp.
func PrintPDF(path string, printerName string) error {
	args := []string{}
	if printerName != "" {
		args = append(args, "-d", printerName)
	}
	args = append(args, path)
	cmd := exec.Command("lp", args...)
	cmd.Stdout = os.Stdout
	cmd.Stderr = os.Stderr
	if err := cmd.Run(); err != nil {
		return fmt.Errorf("lp: %w", err)
	}
	return nil
}
