package hev.htproxy;

/**
 * JNI bridge matching heiher/hev-socks5-tunnel v2.21.0 (src/hev-jni.c).
 * MIT License — Copyright (c) 2019-2023 hev.
 */
public final class TProxyService {
    private static final boolean LOADED;

    static {
        boolean ok = false;
        try {
            System.loadLibrary("hev-socks5-tunnel");
            ok = true;
        } catch (UnsatisfiedLinkError ignored) {
            ok = false;
        }
        LOADED = ok;
    }

    private TProxyService() {}

    public static boolean isNativeLoaded() {
        return LOADED;
    }

    public static native boolean TProxyStartService(String configPath, int fd);

    public static native boolean TProxyStopService();

    public static native boolean TProxyIsRunning();

    /**
     * Returns [txPackets, txBytes, rxPackets, rxBytes].
     */
    public static native long[] TProxyGetStats();
}
