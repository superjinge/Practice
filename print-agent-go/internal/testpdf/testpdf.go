package testpdf

import (
	"fmt"
	"strings"
)

// OnePage builds a minimal one-page PDF with a single text line (ASCII-friendly).
func OnePage(line string, port int) []byte {
	content := fmt.Sprintf("%s\nLocalhost API: 127.0.0.1:%d", line, port)
	return BuildSimplePDF(content)
}

// BuildSimplePDF builds a tiny PDF from one text line (parentheses escaped).
func BuildSimplePDF(line string) []byte {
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
