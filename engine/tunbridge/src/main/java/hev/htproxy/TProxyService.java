package hev.htproxy;

/**
 * Exact JNI binding matching heiher/hev-socks5-tunnel 2.21.0 (src/hev-jni.c).
 * Built cleanly in CI with APP_PLATFORM=android-26 and 16 KB ELF alignment so
 * VEGA preserves true minSdk = 26 support without the prebuilt minSdk 29 AAR.
 */
public final class TProxyService {
    private TProxyService() {
    }

    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    public static native boolean TProxyStartService(String config_path, int fd);

    public static native boolean TProxyStopService();

    public static native boolean TProxyIsRunning();

    public static native long[] TProxyGetStats();
}
