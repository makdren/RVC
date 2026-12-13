package main

// #include <stdint.h>
import "C"

import "unsafe"

//export rvcReadStats
func rvcReadStats(handle C.int, values *C.int64_t) C.int {
	tunnel, ok := tunnelHandles[int32(handle)]
	if !ok {
		return 0
	}
	rx, tx, lastHandshake := tunnel.device.RvcStats()
	out := unsafe.Slice(values, 3)
	out[0] = C.int64_t(rx)
	out[1] = C.int64_t(tx)
	out[2] = C.int64_t(lastHandshake)
	return 1
}
