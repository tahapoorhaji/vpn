//go:build android

package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"math"
	"sync"
	"unsafe"

	"github.com/amnezia-vpn/amneziawg-go/v3/conn"
	"github.com/amnezia-vpn/amneziawg-go/v3/device"
	"github.com/amnezia-vpn/amneziawg-go/v3/tun"
)

type awgHandle struct {
	dev  *device.Device
	bind conn.Bind
}

var (
	awgMu      sync.Mutex
	awgHandles = make(map[int32]*awgHandle)
	awgNextID  int32
)

//export vegaAwgTurnOn
func vegaAwgTurnOn(ifName *C.char, tunFd C.int, settings *C.char) C.int {
	tunDev, _, err := tun.CreateUnmonitoredTUNFromFD(int(tunFd))
	if err != nil {
		return -1
	}
	bind := conn.NewDefaultBind()
	logger := device.NewLogger(device.LogLevelError, "vega-awg: ")
	dev := device.NewDevice(tunDev, bind, logger)
	cfg := C.GoString(settings)
	if err := dev.IpcSet(cfg); err != nil {
		dev.Close()
		return -2
	}
	if err := dev.Up(); err != nil {
		dev.Close()
		return -3
	}
	awgMu.Lock()
	defer awgMu.Unlock()
	for i := int32(0); i < math.MaxInt32; i++ {
		if _, exists := awgHandles[awgNextID]; !exists {
			id := awgNextID
			awgNextID++
			if awgNextID < 0 {
				awgNextID = 0
			}
			awgHandles[id] = &awgHandle{dev: dev, bind: bind}
			return C.int(id)
		}
		awgNextID++
	}
	dev.Close()
	return -4
}

//export vegaAwgTurnOff
func vegaAwgTurnOff(handle C.int) {
	awgMu.Lock()
	h, ok := awgHandles[int32(handle)]
	if ok {
		delete(awgHandles, int32(handle))
	}
	awgMu.Unlock()
	if ok && h != nil {
		h.dev.Close()
	}
}

//export vegaAwgGetSocketV4
func vegaAwgGetSocketV4(handle C.int) C.int {
	awgMu.Lock()
	h, ok := awgHandles[int32(handle)]
	awgMu.Unlock()
	if !ok || h == nil {
		return -1
	}
	p, ok := h.bind.(conn.PeekLookAtSocketFd)
	if !ok {
		return -1
	}
	fd, err := p.PeekLookAtSocketFd4()
	if err != nil {
		return -1
	}
	return C.int(fd)
}

//export vegaAwgGetSocketV6
func vegaAwgGetSocketV6(handle C.int) C.int {
	awgMu.Lock()
	h, ok := awgHandles[int32(handle)]
	awgMu.Unlock()
	if !ok || h == nil {
		return -1
	}
	p, ok := h.bind.(conn.PeekLookAtSocketFd)
	if !ok {
		return -1
	}
	fd, err := p.PeekLookAtSocketFd6()
	if err != nil {
		return -1
	}
	return C.int(fd)
}

//export vegaAwgGetConfig
func vegaAwgGetConfig(handle C.int) *C.char {
	awgMu.Lock()
	h, ok := awgHandles[int32(handle)]
	awgMu.Unlock()
	if !ok || h == nil {
		return nil
	}
	s, err := h.dev.IpcGet()
	if err != nil {
		return nil
	}
	return C.CString(s)
}

//export vegaAwgVersion
func vegaAwgVersion() *C.char {
	return C.CString("3.1.20260814")
}

//export vegaAwgFreeString
func vegaAwgFreeString(s *C.char) {
	if s != nil {
		C.free(unsafe.Pointer(s))
	}
}

func main() {}
