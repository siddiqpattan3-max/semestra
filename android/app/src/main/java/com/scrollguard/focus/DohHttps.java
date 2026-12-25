package com.scrollguard.focus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Opens HTTPS connections with automatic DNS-over-HTTPS (DoH) fallback when
 * mobile carrier/Wi-Fi DNS fails to resolve hosts such as *.supabase.co.
 * Preserves full TLS SNI and certificate hostname verification.
 */
final class DohHttps {
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;
    private static final int DOH_TIMEOUT_MS = 6_000;
    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$");

    private static final class CacheEntry {
        final String ip;
        final long expiresAt;
        CacheEntry(String ip, long expiresAt) {
            this.ip = ip;
            this.expiresAt = expiresAt;
        }
    }

    private static final Map<String, CacheEntry> CACHE = new ConcurrentHashMap<>();

    private DohHttps() { }

    static HttpURLConnection open(URL url) throws IOException {
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            return (HttpURLConnection) url.openConnection();
        }
        String host = url.getHost();
        if (host == null || host.isEmpty() || IPV4.matcher(host).matches()) {
            return (HttpURLConnection) url.openConnection();
        }
        // Fast path: system DNS works
        try {
            InetAddress.getByName(host);
            return (HttpURLConnection) url.openConnection();
        } catch (UnknownHostException ignored) {
            // Fall through to DoH
        }

        String ip = resolveViaDoh(host);
        if (ip == null || ip.isEmpty()) {
            return (HttpURLConnection) url.openConnection();
        }

        int port = url.getPort() > 0 ? url.getPort() : url.getDefaultPort();
        String file = url.getFile();
        URL ipUrl = new URL("https", ip, port, file == null || file.isEmpty() ? "/" : file);
        HttpsURLConnection conn = (HttpsURLConnection) ipUrl.openConnection();
        conn.setRequestProperty("Host", url.getPort() > 0 ? host + ":" + url.getPort() : host);
        conn.setSSLSocketFactory(new SniSocketFactory(HttpsURLConnection.getDefaultSSLSocketFactory(), host));
        HostnameVerifier defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier();
        conn.setHostnameVerifier((hostname, session) -> defaultVerifier.verify(host, session));
        return conn;
    }

    static String resolveViaDoh(String host) {
        long now = System.currentTimeMillis();
        CacheEntry cached = CACHE.get(host);
        if (cached != null && cached.expiresAt > now) {
            return cached.ip;
        }
        String[] endpoints = {
                "https://1.1.1.1/dns-query?name=" + urlEncode(host) + "&type=A",
                "https://8.8.8.8/resolve?name=" + urlEncode(host) + "&type=A",
                "https://dns.google/resolve?name=" + urlEncode(host) + "&type=A"
        };
        for (String endpoint : endpoints) {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
                try {
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(DOH_TIMEOUT_MS);
                    conn.setReadTimeout(DOH_TIMEOUT_MS);
                    conn.setRequestProperty("Accept", "application/dns-json");
                    if (conn.getResponseCode() == 200) {
                        String body = readUtf8(conn.getInputStream());
                        String ip = parseFirstIpv4(body);
                        if (ip != null && !ip.isEmpty()) {
                            CACHE.put(host, new CacheEntry(ip, now + CACHE_TTL_MS));
                            return ip;
                        }
                    }
                } finally {
                    conn.disconnect();
                }
            } catch (Throwable ignored) {
                // Try next DoH resolver
            }
        }
        return null;
    }

    private static final Pattern ANSWER_A = Pattern.compile(
            "\"type\"\\s*:\\s*1\\b[^}]*?\"data\"\\s*:\\s*\"([0-9.]+)\"|\"data\"\\s*:\\s*\"([0-9.]+)\"[^}]*?\"type\"\\s*:\\s*1\\b");

    static String parseFirstIpv4(String dnsJson) {
        if (dnsJson == null || dnsJson.trim().isEmpty()) return null;
        java.util.regex.Matcher m = ANSWER_A.matcher(dnsJson);
        while (m.find()) {
            String candidate = m.group(1) != null ? m.group(1) : m.group(2);
            if (candidate != null && IPV4.matcher(candidate.trim()).matches()) {
                return candidate.trim();
            }
        }
        return null;
    }

    private static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String readUtf8(InputStream in) throws IOException {
        if (in == null) return "";
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static final class SniSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final String sniHost;

        SniSocketFactory(SSLSocketFactory delegate, String sniHost) {
            this.delegate = delegate;
            this.sniHost = sniHost;
        }

        private Socket withSni(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ssl = (SSLSocket) s;
                SSLParameters params = ssl.getSSLParameters();
                params.setServerNames(Collections.singletonList(new SNIHostName(sniHost)));
                ssl.setSSLParameters(params);
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return withSni(delegate.createSocket(s, sniHost, port, autoClose));
        }
        @Override public Socket createSocket(String host, int port) throws IOException {
            return withSni(delegate.createSocket(host, port));
        }
        @Override public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return withSni(delegate.createSocket(host, port, localHost, localPort));
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException {
            return withSni(delegate.createSocket(host, port));
        }
        @Override public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return withSni(delegate.createSocket(address, port, localAddress, localPort));
        }
    }
}
