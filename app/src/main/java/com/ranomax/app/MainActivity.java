package com.ranomax.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_PLAY_VIDEO = 1001;
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();

                // Permite abrir el buscador desde cualquier enlace ranomax://search/ en index.html
                if (url.startsWith("ranomax://search/")) {
                    String query = url.replace("ranomax://search/", "").trim();
                    openSearchActivity(query);
                    return true;
                }

                if (url.startsWith("whatsapp://") || url.startsWith("intent://") || url.startsWith("mailto:") || url.startsWith("tel:")) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        view.getContext().startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(view.getContext(), "WhatsApp no está instalado en este dispositivo", Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
                return false;
            }
        });

        webView.addJavascriptInterface(new RanoMaxBridge(), "RanoMaxBridge");
        webView.loadUrl("file:///android_asset/index.html");
        setContentView(webView);
    }

    private void openSearchActivity(String query) {
        runOnUiThread(() -> {
            Intent searchIntent = new Intent(MainActivity.this, SearchActivity.class);
            if (query != null && !query.trim().isEmpty()) {
                searchIntent.putExtra("query", query.trim());
            }
            startActivity(searchIntent);
        });
    }

    private void openPlayerActivity(String videoUrl, String title, String itemId, long startSec, String serverBase, String apiToken, boolean forResult) {
        runOnUiThread(() -> {
            Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
            intent.putExtra("url", videoUrl);
            intent.putExtra("title", title != null ? title : "RANO MAX");
            if (forResult) {
                intent.putExtra("itemId", itemId);
                intent.putExtra("startSec", startSec);
                intent.putExtra("serverBase", serverBase);
                intent.putExtra("apiToken", apiToken);
                startActivityForResult(intent, REQ_PLAY_VIDEO);
            } else {
                startActivity(intent);
            }
        });
    }

    private String httpGetNative(String urlStr, int connectTimeout, int readTimeout) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "IPTVSmartersPro/3.1.5 (Android)");
            conn.setRequestProperty("Accept", "*/*");
            conn.setConnectTimeout(connectTimeout);
            conn.setReadTimeout(readTimeout);

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER) {
                String newUrl = conn.getHeaderField("Location");
                conn.disconnect();
                if (newUrl != null && !newUrl.isEmpty()) {
                    conn = (HttpURLConnection) new URL(newUrl).openConnection();
                    conn.setRequestProperty("User-Agent", "IPTVSmartersPro/3.1.5 (Android)");
                    conn.setRequestProperty("Accept", "*/*");
                    conn.setConnectTimeout(connectTimeout);
                    conn.setReadTimeout(readTimeout);
                    code = conn.getResponseCode();
                }
            }

            if (code >= 200 && code < 300) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line).append("\n");
                    }
                    return sb.toString();
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return "";
    }

    private String checkIfJellyfinItemIsSearchStrm(String serverBase, String apiToken, String itemId) {
        if (serverBase == null || serverBase.isEmpty() || apiToken == null || apiToken.isEmpty() || itemId == null || itemId.isEmpty()) {
            return null;
        }
        String base = serverBase.replaceAll("/+$", "");
        String[] endpoints = new String[] {
                base + "/Items/" + itemId + "/PlaybackInfo",
                base + "/Items/" + itemId
        };
        String[] methods = new String[] { "POST", "GET" };

        for (int i = 0; i < endpoints.length; i++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(endpoints[i]).openConnection();
                conn.setRequestMethod(methods[i]);
                conn.setRequestProperty("X-Emby-Token", apiToken);
                conn.setRequestProperty("Accept", "application/json");
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                if ("POST".equals(methods[i])) {
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setDoOutput(true);
                    conn.getOutputStream().write("{}".getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            sb.append(line);
                        }
                        String raw = sb.toString();
                        int idx = raw.indexOf("ranomax://search/");
                        if (idx >= 0) {
                            String after = raw.substring(idx + "ranomax://search/".length());
                            int endQuote = after.indexOf('"');
                            if (endQuote > 0) after = after.substring(0, endQuote);
                            after = Uri.decode(after).replace("\\/", "/").trim();
                            if (!after.isEmpty()) {
                                return after;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PLAY_VIDEO && resultCode == RESULT_OK && data != null && webView != null) {
            String itemId = data.getStringExtra("itemId");
            long seconds = data.getLongExtra("seconds", 0L);
            long duration = data.getLongExtra("duration", 0L);
            if (itemId != null && !itemId.isEmpty() && seconds >= 5) {
                String safeId = itemId.replace("'", "\\'");
                String js = "if (typeof window.onVlcProgressSaved === 'function') { window.onVlcProgressSaved('" + safeId + "', " + seconds + ", " + duration + "); }";
                webView.post(() -> webView.evaluateJavascript(js, null));
            }
        }
    }

    public class RanoMaxBridge {
        @JavascriptInterface
        public void playWithVlc(String videoUrl, String title) {
            if (videoUrl != null && videoUrl.startsWith("ranomax://search/")) {
                openSearchActivity(videoUrl.replace("ranomax://search/", ""));
                return;
            }
            openPlayerActivity(videoUrl, title, null, 0L, null, null, false);
        }

        @JavascriptInterface
        public void playWithVlcResume(String videoUrl, String title, String itemId, long startSec, String serverBase, String apiToken) {
            if (videoUrl != null && videoUrl.startsWith("ranomax://search/")) {
                openSearchActivity(videoUrl.replace("ranomax://search/", ""));
                return;
            }

            new Thread(() -> {
                String searchQuery = checkIfJellyfinItemIsSearchStrm(serverBase, apiToken, itemId);
                if (searchQuery != null && !searchQuery.isEmpty()) {
                    openSearchActivity(searchQuery);
                } else {
                    openPlayerActivity(videoUrl, title, itemId, startSec, serverBase, apiToken, true);
                }
            }).start();
        }

        @JavascriptInterface
        public String fetchUrl(String urlStr) {
            // Descarga nativa sin CORS ni bloqueo HTTP para Xtream API, EPG y listas M3U
            return httpGetNative(urlStr, 10000, 25000);
        }

        @JavascriptInterface
        public void openSearch(String query) {
            openSearchActivity(query);
        }

        @JavascriptInterface
        public void requestVideoFullscreen() {
            // La reproducción ya se abre a pantalla completa en PlayerActivity
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
