# Keep JNI bridge class and methods for hev-socks5-tunnel
-keep class hev.htproxy.TProxyService {
    public static native <methods>;
    static <clinit>();
}

# Keep Room entities & DAOs
-keep class com.adshield.app.database.** { *; }

# Keep OkHttp optional platform classes warnings quiet
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
