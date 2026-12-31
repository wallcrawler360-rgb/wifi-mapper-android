package com.wifi.mapper;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_PERMS = 101;
    private WebView webView;
    private WifiManager wifiManager;
    private boolean receiverRegistered = false;

    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            sendScanResultsToWeb();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.addJavascriptInterface(new WifiBridge(), "AndroidWifi");
        setContentView(webView);

        webView.loadUrl("file:///android_asset/index.html");
        ensurePermissions();
    }

    private void ensurePermissions() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERMS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(scanReceiver, filter);
            }
            receiverRegistered = true;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiverRegistered) {
            unregisterReceiver(scanReceiver);
            receiverRegistered = false;
        }
    }

    private boolean isLocationEnabled() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return lm.isLocationEnabled();
        }
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    private void sendScanResultsToWeb() {
        JSONArray arr = new JSONArray();
        String status = "OK";
        try {
            if (wifiManager == null) {
                status = "WifiManager unavailable";
            } else {
                List<ScanResult> results = wifiManager.getScanResults();
                if (results != null) {
                    for (ScanResult r : results) {
                        if (r.SSID == null || r.SSID.isEmpty()) continue;
                        JSONObject obj = new JSONObject();
                        obj.put("ssid", r.SSID);
                        obj.put("level", r.level);
                        arr.put(obj);
                    }
                }
                if (arr.length() == 0 && !isLocationEnabled()) {
                    status = "0 SSIDs returned (Android blocks scan results when Location is off)";
                } else {
                    status = "Found " + arr.length() + " SSIDs";
                }
            }
        } catch (SecurityException se) {
            status = "Permission denied for Wi-Fi scan";
        } catch (Exception e) {
            status = "Scan error: " + e.getMessage();
        }

        final String jsonArg = JSONObject.quote(arr.toString());
        final String statusArg = JSONObject.quote(status);
        runOnUiThread(() -> webView.evaluateJavascript(
            "window.onWifiResults && window.onWifiResults(" + jsonArg + ", " + statusArg + ");",
            null
        ));
    }

    public class WifiBridge {
        @JavascriptInterface
        public void scan() {
            runOnUiThread(() -> {
                ensurePermissions();
                if (wifiManager != null) {
                    try {
                        wifiManager.startScan();
                    } catch (Exception ignored) {}
                }
                sendScanResultsToWeb();
            });
        }
    }
}
