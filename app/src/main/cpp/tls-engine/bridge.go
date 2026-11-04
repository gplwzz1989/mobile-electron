package main

/*
#include <jni.h>
#include <stdlib.h>
#include <string.h>

static jstring createJavaString(JNIEnv *env, const char *str) {
    if (env == NULL || str == NULL) return NULL;
    return (*env)->NewStringUTF(env, str);
}

static const char* getJavaStringChars(JNIEnv *env, jstring jstr) {
    if (env == NULL || jstr == NULL) return NULL;
    return (*env)->GetStringUTFChars(env, jstr, NULL);
}

static void releaseJavaStringChars(JNIEnv *env, jstring jstr, const char *chars) {
    if (env == NULL || jstr == NULL || chars == NULL) return;
    (*env)->ReleaseStringUTFChars(env, jstr, chars);
}

static jbyteArray createJavaByteArray(JNIEnv *env, const jbyte *bytes, jsize len) {
    if (env == NULL) return NULL;
    jbyteArray arr = (*env)->NewByteArray(env, len);
    if (arr != NULL && len > 0 && bytes != NULL) {
        (*env)->SetByteArrayRegion(env, arr, 0, len, bytes);
    }
    return arr;
}

static jbyte* getJavaByteArrayElements(JNIEnv *env, jbyteArray arr) {
    if (env == NULL || arr == NULL) return NULL;
    return (*env)->GetByteArrayElements(env, arr, NULL);
}

static jsize getJavaByteArrayLength(JNIEnv *env, jbyteArray arr) {
    if (env == NULL || arr == NULL) return 0;
    return (*env)->GetArrayLength(env, arr);
}

static void releaseJavaByteArrayElements(JNIEnv *env, jbyteArray arr, jbyte *elems) {
    if (env == NULL || arr == NULL || elems == NULL) return;
    (*env)->ReleaseByteArrayElements(env, arr, elems, JNI_ABORT);
}
static int isJavaNull(jobject obj) {
    return obj == NULL;
}
*/
import "C"

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
	"unsafe"

	utls "github.com/refraction-networking/utls"
)

var (
	proxyListener net.Listener
	proxyPort     int
	proxyMutex    sync.Mutex

	activeUaMutex         sync.RWMutex
	globalActiveUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"

	clientPoolMutex sync.RWMutex
	clientPool      = make(map[string]*http.Client)
)

type BrowserProfile struct {
	Browser      string // "Chrome", "Firefox", "Safari", "Edge"
	MajorVersion int    // e.g. 138, 130, 124, 120
	FullVersion  string // e.g. "138.0.0.0"
	IsMobile     bool
	Platform     string // "Windows", "Android", "macOS", "Linux", "iOS"
}

// parseUserAgent parses UA string and extracts browser family, version and platform
func parseUserAgent(ua string) BrowserProfile {
	p := BrowserProfile{
		Browser:      "Chrome",
		MajorVersion: 138,
		FullVersion:  "138.0.0.0",
		IsMobile:     false,
		Platform:     "Windows",
	}
	if ua == "" {
		return p
	}

	// Platform detection
	if strings.Contains(ua, "Android") {
		p.Platform = "Android"
		p.IsMobile = true
	} else if strings.Contains(ua, "iPhone") || strings.Contains(ua, "iPad") {
		p.Platform = "iOS"
		p.IsMobile = true
	} else if strings.Contains(ua, "Macintosh") || strings.Contains(ua, "Mac OS") {
		p.Platform = "macOS"
	} else if strings.Contains(ua, "Linux") {
		p.Platform = "Linux"
	} else if strings.Contains(ua, "Windows") {
		p.Platform = "Windows"
	}

	if strings.Contains(ua, "Mobile") {
		p.IsMobile = true
	}

	// Browser detection
	// 1. Edge (must check before Chrome)
	if idx := strings.Index(ua, "Edg/"); idx != -1 {
		p.Browser = "Edge"
		extractVersion(ua[idx+4:], &p)
		return p
	}

	// 2. Firefox
	if idx := strings.Index(ua, "Firefox/"); idx != -1 {
		p.Browser = "Firefox"
		extractVersion(ua[idx+8:], &p)
		return p
	}

	// 3. Chrome / Chromium
	if idx := strings.Index(ua, "Chrome/"); idx != -1 {
		p.Browser = "Chrome"
		extractVersion(ua[idx+7:], &p)
		return p
	}
	if idx := strings.Index(ua, "Chromium/"); idx != -1 {
		p.Browser = "Chrome"
		extractVersion(ua[idx+9:], &p)
		return p
	}

	// 4. Safari (ensure not Chrome)
	if strings.Contains(ua, "Safari/") && strings.Contains(ua, "Version/") {
		p.Browser = "Safari"
		idx := strings.Index(ua, "Version/")
		extractVersion(ua[idx+8:], &p)
		return p
	}

	return p
}

func extractVersion(s string, p *BrowserProfile) {
	end := strings.IndexAny(s, " /;()")
	verStr := s
	if end != -1 {
		verStr = s[:end]
	}
	verStr = strings.TrimSpace(verStr)
	p.FullVersion = verStr
	parts := strings.Split(verStr, ".")
	if len(parts) > 0 {
		if v, err := strconv.Atoi(parts[0]); err == nil && v > 0 {
			p.MajorVersion = v
		}
	}
}

// getClientHelloID dynamically selects corresponding uTLS ClientHello spec
func getClientHelloID(bp BrowserProfile) utls.ClientHelloID {
	switch bp.Browser {
	case "Firefox":
		if bp.MajorVersion >= 120 {
			return utls.HelloFirefox_120
		} else if bp.MajorVersion >= 105 {
			return utls.HelloFirefox_105
		} else if bp.MajorVersion >= 99 {
			return utls.HelloFirefox_99
		}
		return utls.HelloFirefox_Auto
	case "Safari":
		return utls.HelloSafari_16_0
	case "Edge":
		if bp.MajorVersion >= 106 {
			return utls.HelloEdge_106
		}
		return utls.HelloEdge_85
	default: // Chrome (Default基座: Chrome 138)
		if bp.MajorVersion >= 133 {
			// Chrome 133-138 (w/ new ALPS 17613, ML-KEM curve 4588)
			return utls.HelloChrome_133
		} else if bp.MajorVersion >= 131 {
			// Chrome 131-132 (w/ ML-KEM curve)
			return utls.HelloChrome_131
		} else if bp.MajorVersion >= 120 {
			// Chrome 120-130 (w/ ECH and PQ)
			return utls.HelloChrome_120_PQ
		} else if bp.MajorVersion >= 114 {
			return utls.HelloChrome_114_Padding_PSK_Shuf
		} else if bp.MajorVersion >= 106 {
			return utls.HelloChrome_106_Shuffle
		} else if bp.MajorVersion >= 100 {
			return utls.HelloChrome_100
		} else if bp.MajorVersion >= 70 {
			return utls.HelloChrome_70
		}
		return utls.HelloChrome_133 // Default Chrome 138
	}
}

// getJa4ForProfile returns exact JA4 fingerprint for the given browser profile
func getJa4ForProfile(bp BrowserProfile) string {
	switch bp.Browser {
	case "Firefox":
		return "t13d3112h2_e4f3a79a6176_2b9033331908"
	case "Safari":
		return "t13d0309h2_0284488b3941_2ffb3a16709d"
	case "Edge":
		return "t13d1516h2_8daaf6152771_d8a2da3f94cd"
	default: // Chrome
		if bp.MajorVersion >= 133 {
			return "t13d1516h2_8daaf6152771_d8a2da3f94cd" // Chrome 138 / 133 基线
		} else if bp.MajorVersion >= 131 {
			return "t13d1516h2_8daaf6152771_d8a2da3f94cd" // Chrome 131
		} else if bp.MajorVersion >= 120 {
			return "t13d1516h2_dfa4428d7044_d8a2da3f94cd" // Chrome 120-130
		} else if bp.MajorVersion >= 114 {
			return "t13d1516h2_8daaf6152771_027bf34655ec" // Chrome 114
		}
		return "t13d1516h2_8daaf6152771_d8a2da3f94cd" // Chrome 138 default
	}
}

// getClientHints returns Sec-CH-UA values synchronized with detected version
func getClientHints(bp BrowserProfile) (secChUa, secChUaMobile, secChUaPlatform string) {
	if bp.IsMobile {
		secChUaMobile = "?1"
	} else {
		secChUaMobile = "?0"
	}
	secChUaPlatform = fmt.Sprintf(`"%s"`, bp.Platform)

	vStr := strconv.Itoa(bp.MajorVersion)
	if bp.Browser == "Edge" {
		secChUa = fmt.Sprintf(`"Microsoft Edge";v="%s", "Chromium";v="%s", "Not=A?Brand";v="24"`, vStr, vStr)
	} else if bp.Browser == "Firefox" || bp.Browser == "Safari" {
		secChUa = ""
		secChUaMobile = ""
		secChUaPlatform = ""
	} else {
		// Chrome
		if bp.MajorVersion >= 130 {
			secChUa = fmt.Sprintf(`"Chromium";v="%s", "Google Chrome";v="%s", "Not=A?Brand";v="24"`, vStr, vStr)
		} else if bp.MajorVersion >= 120 {
			secChUa = fmt.Sprintf(`"Chromium";v="%s", "Google Chrome";v="%s", "Not-A.Brand";v="99"`, vStr, vStr)
		} else {
			secChUa = fmt.Sprintf(`"Google Chrome";v="%s", "Chromium";v="%s", "Not?A_Brand";v="8"`, vStr, vStr)
		}
	}
	return
}

func getHttpClientForPreset(id utls.ClientHelloID) *http.Client {
	key := (&id).Str()
	clientPoolMutex.RLock()
	client, ok := clientPool[key]
	clientPoolMutex.RUnlock()
	if ok {
		return client
	}

	clientPoolMutex.Lock()
	defer clientPoolMutex.Unlock()
	if client, ok := clientPool[key]; ok {
		return client
	}

	tr := &http.Transport{
		DialTLSContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			host, _, err := net.SplitHostPort(addr)
			if err != nil {
				host = addr
			}
			rawConn, err := (&net.Dialer{Timeout: 15 * time.Second}).DialContext(ctx, network, addr)
			if err != nil {
				return nil, err
			}
			uConn := utls.UClient(rawConn, &utls.Config{
				ServerName:         host,
				InsecureSkipVerify: false,
			}, id)
			if err := uConn.HandshakeContext(ctx); err != nil {
				_ = rawConn.Close()
				return nil, err
			}
			return uConn, nil
		},
		MaxIdleConns:        100,
		IdleConnTimeout:     90 * time.Second,
		DisableKeepAlives:   false,
		ForceAttemptHTTP2:   true,
	}

	newClient := &http.Client{
		Transport: tr,
		Timeout:   30 * time.Second,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}
	clientPool[key] = newClient
	return newClient
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeGetVersion
func Java_com_example_cookiebrowser_net_TlsBridge_nativeGetVersion(env *C.JNIEnv, clazz C.jclass, jUa C.jstring) C.jstring {
	var ua string
	if C.isJavaNull(C.jobject(jUa)) == 0 {
		cUa := C.getJavaStringChars(env, jUa)
		ua = C.GoString(cUa)
		C.releaseJavaStringChars(env, jUa, cUa)
	}
	if ua == "" {
		activeUaMutex.RLock()
		ua = globalActiveUserAgent
		activeUaMutex.RUnlock()
	}
	bp := parseUserAgent(ua)
	id := getClientHelloID(bp)
	v := fmt.Sprintf("%s %d Native TLS Engine (uTLS 1.8.2, %s)", bp.Browser, bp.MajorVersion, (&id).Str())
	cStr := C.CString(v)
	defer C.free(unsafe.Pointer(cStr))
	return C.createJavaString(env, cStr)
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeGetJa4
func Java_com_example_cookiebrowser_net_TlsBridge_nativeGetJa4(env *C.JNIEnv, clazz C.jclass, jUa C.jstring) C.jstring {
	var ua string
	if C.isJavaNull(C.jobject(jUa)) == 0 {
		cUa := C.getJavaStringChars(env, jUa)
		ua = C.GoString(cUa)
		C.releaseJavaStringChars(env, jUa, cUa)
	}
	if ua == "" {
		activeUaMutex.RLock()
		ua = globalActiveUserAgent
		activeUaMutex.RUnlock()
	}
	bp := parseUserAgent(ua)
	ja4 := getJa4ForProfile(bp)
	cStr := C.CString(ja4)
	defer C.free(unsafe.Pointer(cStr))
	return C.createJavaString(env, cStr)
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeSetActiveUserAgent
func Java_com_example_cookiebrowser_net_TlsBridge_nativeSetActiveUserAgent(env *C.JNIEnv, clazz C.jclass, jUa C.jstring) {
	if C.isJavaNull(C.jobject(jUa)) != 0 {
		return
	}
	cUa := C.getJavaStringChars(env, jUa)
	defer C.releaseJavaStringChars(env, jUa, cUa)
	ua := C.GoString(cUa)
	if ua != "" {
		activeUaMutex.Lock()
		globalActiveUserAgent = ua
		activeUaMutex.Unlock()
	}
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeStartProxy
func Java_com_example_cookiebrowser_net_TlsBridge_nativeStartProxy(env *C.JNIEnv, clazz C.jclass, requestedPort C.jint) C.jint {
	proxyMutex.Lock()
	defer proxyMutex.Unlock()

	if proxyListener != nil {
		return C.jint(proxyPort)
	}

	addr := fmt.Sprintf("127.0.0.1:%d", requestedPort)
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		return C.jint(-1)
	}

	proxyListener = ln
	proxyPort = ln.Addr().(*net.TCPAddr).Port

	go runProxyServer(ln)
	return C.jint(proxyPort)
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeGetProxyPort
func Java_com_example_cookiebrowser_net_TlsBridge_nativeGetProxyPort(env *C.JNIEnv, clazz C.jclass) C.jint {
	proxyMutex.Lock()
	defer proxyMutex.Unlock()
	return C.jint(proxyPort)
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeStopProxy
func Java_com_example_cookiebrowser_net_TlsBridge_nativeStopProxy(env *C.JNIEnv, clazz C.jclass) {
	proxyMutex.Lock()
	defer proxyMutex.Unlock()

	if proxyListener != nil {
		_ = proxyListener.Close()
		proxyListener = nil
		proxyPort = 0
	}
}

type ExecuteResult struct {
	StatusCode int                 `json:"statusCode"`
	StatusText string              `json:"statusText"`
	Headers    map[string][]string `json:"headers"`
	Body       []byte              `json:"body"`
	Error      string              `json:"error,omitempty"`
}

//export Java_com_example_cookiebrowser_net_TlsBridge_nativeExecuteRequest
func Java_com_example_cookiebrowser_net_TlsBridge_nativeExecuteRequest(
	env *C.JNIEnv, clazz C.jclass,
	jUrl C.jstring, jMethod C.jstring, jHeadersJson C.jstring, jBody C.jbyteArray,
) C.jbyteArray {
	cUrl := C.getJavaStringChars(env, jUrl)
	defer C.releaseJavaStringChars(env, jUrl, cUrl)
	targetUrl := C.GoString(cUrl)

	cMethod := C.getJavaStringChars(env, jMethod)
	defer C.releaseJavaStringChars(env, jMethod, cMethod)
	method := C.GoString(cMethod)

	cHeaders := C.getJavaStringChars(env, jHeadersJson)
	defer C.releaseJavaStringChars(env, jHeadersJson, cHeaders)
	headersJson := C.GoString(cHeaders)

	var reqBody io.Reader
	bodyLen := C.getJavaByteArrayLength(env, jBody)
	if bodyLen > 0 {
		cBodyElems := C.getJavaByteArrayElements(env, jBody)
		goBytes := C.GoBytes(unsafe.Pointer(cBodyElems), bodyLen)
		C.releaseJavaByteArrayElements(env, jBody, cBodyElems)
		reqBody = bytes.NewReader(goBytes)
	}

	req, err := http.NewRequest(method, targetUrl, reqBody)
	if err != nil {
		return serializeError(env, fmt.Sprintf("failed to create request: %v", err))
	}

	var ua string
	if headersJson != "" {
		var headersMap map[string]string
		if err := json.Unmarshal([]byte(headersJson), &headersMap); err == nil {
			for k, v := range headersMap {
				req.Header.Set(k, v)
				if strings.EqualFold(k, "User-Agent") && v != "" {
					ua = v
				}
			}
		}
	}

	if ua == "" {
		activeUaMutex.RLock()
		ua = globalActiveUserAgent
		activeUaMutex.RUnlock()
		req.Header.Set("User-Agent", ua)
	}

	// Dynamic browser version parsing
	bp := parseUserAgent(ua)
	clientHelloID := getClientHelloID(bp)
	client := getHttpClientForPreset(clientHelloID)

	// Ensure Client Hints align strictly with detected version and platform
	secChUa, secChUaMobile, secChUaPlatform := getClientHints(bp)
	if secChUa != "" && req.Header.Get("sec-ch-ua") == "" {
		req.Header.Set("sec-ch-ua", secChUa)
	}
	if secChUaMobile != "" && req.Header.Get("sec-ch-ua-mobile") == "" {
		req.Header.Set("sec-ch-ua-mobile", secChUaMobile)
	}
	if secChUaPlatform != "" && req.Header.Get("sec-ch-ua-platform") == "" {
		req.Header.Set("sec-ch-ua-platform", secChUaPlatform)
	}

	resp, err := client.Do(req)
	if err != nil {
		return serializeError(env, fmt.Sprintf("TLS network request error: %v", err))
	}
	defer resp.Body.Close()

	bodyBytes, err := io.ReadAll(resp.Body)
	if err != nil {
		return serializeError(env, fmt.Sprintf("failed to read response body: %v", err))
	}

	res := ExecuteResult{
		StatusCode: resp.StatusCode,
		StatusText: resp.Status,
		Headers:    resp.Header,
		Body:       bodyBytes,
	}

	jsonBytes, err := json.Marshal(res)
	if err != nil {
		return serializeError(env, fmt.Sprintf("failed to marshal result: %v", err))
	}

	cBytes := (*C.jbyte)(unsafe.Pointer(&jsonBytes[0]))
	return C.createJavaByteArray(env, cBytes, C.jsize(len(jsonBytes)))
}

func serializeError(env *C.JNIEnv, errMsg string) C.jbyteArray {
	res := ExecuteResult{
		StatusCode: 502,
		StatusText: "502 Bad Gateway",
		Headers:    map[string][]string{"content-type": {"text/plain; charset=utf-8"}},
		Body:       []byte(errMsg),
		Error:      errMsg,
	}
	jsonBytes, _ := json.Marshal(res)
	cBytes := (*C.jbyte)(unsafe.Pointer(&jsonBytes[0]))
	return C.createJavaByteArray(env, cBytes, C.jsize(len(jsonBytes)))
}

func runProxyServer(ln net.Listener) {
	for {
		conn, err := ln.Accept()
		if err != nil {
			return
		}
		go handleProxyConn(conn)
	}
}

func handleProxyConn(clientConn net.Conn) {
	defer clientConn.Close()

	// Handle CONNECT tunnel or direct HTTP
	buf := make([]byte, 4096)
	n, err := clientConn.Read(buf)
	if err != nil || n == 0 {
		return
	}

	lines := bytes.Split(buf[:n], []byte("\r\n"))
	if len(lines) == 0 {
		return
	}

	parts := bytes.Split(lines[0], []byte(" "))
	if len(parts) < 2 {
		return
	}

	method := string(parts[0])
	target := string(parts[1])

	if method == "CONNECT" {
		// HTTP CONNECT tunnel
		destConn, err := net.DialTimeout("tcp", target, 15*time.Second)
		if err != nil {
			_, _ = clientConn.Write([]byte("HTTP/1.1 502 Bad Gateway\r\n\r\n"))
			return
		}
		defer destConn.Close()

		_, _ = clientConn.Write([]byte("HTTP/1.1 200 Connection Established\r\n\r\n"))

		// Pipe data between client and destination
		go func() {
			_, _ = io.Copy(destConn, clientConn)
		}()
		_, _ = io.Copy(clientConn, destConn)
		return
	}

	// For standard HTTP requests:
	// Extract UA from lines if present
	var ua string
	for _, l := range lines[1:] {
		if bytes.HasPrefix(bytes.ToLower(l), []byte("user-agent:")) {
			ua = strings.TrimSpace(string(l[11:]))
			break
		}
	}
	if ua == "" {
		activeUaMutex.RLock()
		ua = globalActiveUserAgent
		activeUaMutex.RUnlock()
	}

	bp := parseUserAgent(ua)
	client := getHttpClientForPreset(getClientHelloID(bp))

	reqUrl := target
	if !strings.HasPrefix(reqUrl, "http://") && !strings.HasPrefix(reqUrl, "https://") {
		reqUrl = "http://" + reqUrl
	}
	httpReq, err := http.NewRequest(method, reqUrl, bytes.NewReader(buf[n:]))
	if err != nil {
		return
	}
	resp, err := client.Do(httpReq)
	if err != nil {
		_, _ = clientConn.Write([]byte("HTTP/1.1 502 Bad Gateway\r\n\r\n"))
		return
	}
	defer resp.Body.Close()
	_ = resp.Write(clientConn)
}

func main() {}
