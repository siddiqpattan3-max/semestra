package com.scrollguard.focus;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

/** Reads connected Wi-Fi only when a schedule asks for it; it never requests GPS updates. */
final class NetworkConditions {
    private NetworkConditions() { }
    static boolean onWifi(Context c) {
        ConnectivityManager manager = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(manager.getActiveNetwork());
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }
    static String wifiName(Context c) {
        if (!onWifi(c) || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return "";
        WifiManager manager = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = manager == null ? null : manager.getConnectionInfo();
        String value = info == null ? "" : info.getSSID();
        if (value == null || "<unknown ssid>".equalsIgnoreCase(value)) return "";
        return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"") ? value.substring(1, value.length() - 1) : value;
    }
    static boolean matches(Context c, String required) {
        if (required == null || required.trim().isEmpty()) return true;
        if ("*".equals(required.trim())) return onWifi(c);
        return required.trim().equalsIgnoreCase(wifiName(c));
    }
}
