//go:build windows

package trayicon

import "encoding/base64"

// 16x16 Windows ICO (blue square placeholder).
const iconBase64 = "AAABAAEAEBAAAAAAIABeAAAAFgAAAIlQTkcNChoKAAAADUlIRFIAAAAQAAAAEAgGAAAAH/P/YQAAACVJREFUeJxjZKj6/5+BAsBEieZRAyCAiYFCwDRqAMOoAQyUGwAARTkCmFWGWVwAAAAASUVORK5CYII="

func Icon() []byte {
	b, err := base64.StdEncoding.DecodeString(iconBase64)
	if err != nil {
		return nil
	}
	return b
}
