//go:build !windows

package rvcbridge

import "github.com/redstone-md/veil/core/internal/outbound"

func setupWindowsBypass(string) outbound.DialFunc {
	return nil
}
