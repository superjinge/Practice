// Package buildinfo holds release metadata (overridable via -ldflags -X).
package buildinfo

// Version is the agent semver shown in /health and /ready.
// Release builds should set: -ldflags "-X github.com/example/print-agent-go/internal/buildinfo.Version=1.2.3"
var Version = "0.1.0"
