package com.scrollguard.focus;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Lightweight pure-Java RFC 6455 TLS WebSocket client for Supabase Realtime
 * (Phoenix v1 protocol: postgres_changes + broadcast typing + heartbeat).
 * Zero external dependencies; uses DohHttps fallback when ISP DNS fails.
 */
final class SupabaseRealtime {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final SecureRandom RNG = new SecureRandom();

    interface Listener {
        void onDatabaseChange();
        void onTyping(String username);
        void onDisconnected();
    }

    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger ref = new AtomicInteger(1);
    private volatile SSLSocket socket;
    private volatile OutputStream out;
    private volatile String activeTopic = "";
    private Thread readerThread;
    private Thread heartbeatThread;

    static SupabaseRealtime connect(Context context, String topicSuffix, String table,
                                    String filter, Listener listener) {
        SupabaseRealtime rt = new SupabaseRealtime();
        Context app = context.getApplicationContext();
        new Thread(() -> rt.runLoop(app, topicSuffix, table, filter, listener), "sb-realtime").start();
        return rt;
    }

    private void runLoop(Context app, String topicSuffix, String table, String filter, Listener listener) {
        try {
            String baseUrl = SupabaseClient.projectUrl(app);
            String anon = SupabaseClient.anonKey(app);
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) return;

            URL u = new URL(baseUrl);
            String host = u.getHost();
            String connectHost = host;
            try {
                InetAddress.getByName(host);
            } catch (UnknownHostException e) {
                String ip = DohHttps.resolveViaDoh(host);
                if (ip != null && !ip.isEmpty()) connectHost = ip;
            }

            SSLSocketFactory factory = HttpsURLConnection.getDefaultSSLSocketFactory();
            SSLSocket ssl = (SSLSocket) factory.createSocket();
            ssl.connect(new InetSocketAddress(connectHost, 443), 10_000);
            SSLParameters params = ssl.getSSLParameters();
            params.setServerNames(Collections.singletonList(new SNIHostName(host)));
            ssl.setSSLParameters(params);
            ssl.startHandshake();
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.getSession())) {
                ssl.close();
                throw new IOException("TLS hostname mismatch");
            }
            this.socket = ssl;
            this.out = ssl.getOutputStream();

            byte[] keyBytes = new byte[16];
            RNG.nextBytes(keyBytes);
            String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
            String path = "/realtime/v1/websocket?apikey=" + anon + "&vsn=1.0.0";
            String req = "GET " + path + " HTTP/1.1\r\n"
                    + "Host: " + host + "\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                    + "Sec-WebSocket-Version: 13\r\n\r\n";
            out.write(req.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            InputStream in = ssl.getInputStream();
            String statusLine = readHttpHeaders(in);
            if (!statusLine.contains("101")) {
                throw new IOException("WebSocket upgrade failed: " + statusLine);
            }

            activeTopic = "realtime:" + topicSuffix;
            JSONObject pgChange = new JSONObject()
                    .put("event", "*")
                    .put("schema", "public")
                    .put("table", table);
            if (filter != null && !filter.isEmpty()) pgChange.put("filter", filter);

            JSONObject joinPayload = new JSONObject()
                    .put("config", new JSONObject()
                            .put("broadcast", new JSONObject().put("self", false))
                            .put("postgres_changes", new JSONArray().put(pgChange)))
                    .put("access_token", token);

            sendPhoenix("phx_join", activeTopic, joinPayload);

            heartbeatThread = new Thread(() -> {
                while (!closed.get()) {
                    try {
                        Thread.sleep(25_000);
                        if (closed.get()) break;
                        sendPhoenix("heartbeat", "phoenix", new JSONObject());
                    } catch (Throwable ignored) {
                        break;
                    }
                }
            }, "sb-rt-hb");
            heartbeatThread.start();

            while (!closed.get()) {
                String frame = readTextFrame(in);
                if (frame == null) break;
                try {
                    JSONObject msg = new JSONObject(frame);
                    String ev = msg.optString("event");
                    if ("postgres_changes".equals(ev)) {
                        MAIN.post(listener::onDatabaseChange);
                    } else if ("broadcast".equals(ev)) {
                        JSONObject p = msg.optJSONObject("payload");
                        if (p != null && "typing".equals(p.optString("event"))) {
                            JSONObject inner = p.optJSONObject("payload");
                            String who = inner == null ? "" : inner.optString("user", "");
                            if (!who.isEmpty()) MAIN.post(() -> listener.onTyping(who));
                        }
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) {
        } finally {
            close();
            MAIN.post(listener::onDisconnected);
        }
    }

    void sendTyping(String username) {
        if (closed.get() || activeTopic.isEmpty() || username == null || username.isEmpty()) return;
        new Thread(() -> {
            try {
                JSONObject p = new JSONObject()
                        .put("type", "broadcast")
                        .put("event", "typing")
                        .put("payload", new JSONObject().put("user", username));
                sendPhoenix("broadcast", activeTopic, p);
            } catch (Throwable ignored) { }
        }).start();
    }

    private synchronized void sendPhoenix(String event, String topic, JSONObject payload) throws IOException {
        if (closed.get() || out == null) return;
        JSONObject msg = new JSONObject();
        try {
            msg.put("topic", topic)
               .put("event", event)
               .put("payload", payload)
               .put("ref", String.valueOf(ref.getAndIncrement()));
        } catch (Exception ignored) { }
        writeTextFrame(out, msg.toString());
    }

    void close() {
        if (!closed.compareAndSet(false, true)) return;
        try { if (socket != null) socket.close(); } catch (Throwable ignored) { }
    }

    private static String readHttpHeaders(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b, prev = 0;
        String firstLine = "";
        while ((b = in.read()) != -1) {
            sb.append((char) b);
            if (b == '\n' && firstLine.isEmpty()) firstLine = sb.toString().trim();
            int len = sb.length();
            if (len >= 4 && sb.charAt(len - 4) == '\r' && sb.charAt(len - 3) == '\n'
                    && sb.charAt(len - 2) == '\r' && sb.charAt(len - 1) == '\n') {
                return firstLine;
            }
            prev = b;
        }
        throw new EOFException("Unexpected EOF during WS handshake");
    }

    private static synchronized void writeTextFrame(OutputStream out, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int len = data.length;
        out.write(0x81); // FIN + text frame
        if (len <= 125) {
            out.write(0x80 | len);
        } else if (len <= 65535) {
            out.write(0x80 | 126);
            out.write((len >> 8) & 0xff);
            out.write(len & 0xff);
        } else {
            throw new IOException("Frame too large");
        }
        byte[] mask = new byte[4];
        RNG.nextBytes(mask);
        out.write(mask);
        byte[] masked = new byte[len];
        for (int i = 0; i < len; i++) masked[i] = (byte) (data[i] ^ mask[i % 4]);
        out.write(masked);
        out.flush();
    }

    private static String readTextFrame(InputStream in) throws IOException {
        while (true) {
            int b1 = in.read();
            if (b1 == -1) return null;
            int opcode = b1 & 0x0f;
            int b2 = in.read();
            if (b2 == -1) return null;
            boolean masked = (b2 & 0x80) != 0;
            long len = b2 & 0x7f;
            if (len == 126) {
                int hi = in.read(), lo = in.read();
                if (hi == -1 || lo == -1) return null;
                len = ((hi & 0xff) << 8) | (lo & 0xff);
            } else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) {
                    int x = in.read();
                    if (x == -1) return null;
                    len = (len << 8) | (x & 0xff);
                }
            }
            byte[] mask = new byte[4];
            if (masked) readFully(in, mask);
            if (len > 2_000_000) throw new IOException("WS frame too big");
            byte[] payload = new byte[(int) len];
            readFully(in, payload);
            if (masked) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
            if (opcode == 0x8) return null; // Close
            if (opcode == 0x9) continue; // Ping -> skip (server rarely pings; heartbeat keeps alive)
            if (opcode == 0x1) return new String(payload, StandardCharsets.UTF_8);
        }
    }

    private static void readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new EOFException();
            off += n;
        }
    }
}
