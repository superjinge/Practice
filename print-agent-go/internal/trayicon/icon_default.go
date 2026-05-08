//go:build !windows

package trayicon

func Icon() []byte {
	return nil
}
