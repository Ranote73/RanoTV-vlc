package com.ranomax.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_PLAY_VIDEO = 1001;
    private static final String GITHUB_RELEASES_API =
            "https://api.github.com/repos/Ranote73/RanoTV-vlc/releases/latest";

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

        // Comprueba en segundo plano si hay una nueva versión en GitHub Releases
        checkForUpdates();
    }

    private void checkForUpdates() {
        new Thread(() -> {
            try {
                String json = httpGetNative(GITHUB_RELEASES_API, 6000, 8000);
                if (json == null || json.trim().isEmpty()) return;

                JSONObject release = new JSONObject(json);
                String tagName = release.optString("tag_name", "").trim();
                String releaseNotes = release.optString("body", "").trim();
                String htmlUrl = release.optString("html_url", "").trim();
                String apkUrl = htmlUrl;

                // Busca directamente el enlace de descarga del archivo .apk adjunto al Release
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject asset = assets.optJSONObject(i);
                        if (asset == null) continue;
                        String name = asset.optString("name", "").toLowerCase();
                        String dl = asset.optString("browser_download_url", "").trim();
                        if (name.endsWith(".apk") && !dl.isEmpty()) {
                            apkUrl = dl;
                            break;
                        }
                    }
                }

                if (tagName.isEmpty() || apkUrl.isEmpty()) return;

                String currentVersion = getCurrentVersionName();
                if (isNewerVersion(tagName, currentVersion)) {
                    final String finalTag = tagName;
                    final String finalApkUrl = apkUrl;
                    final String finalNotes = releaseNotes.isEmpty()
                            ? "Hay mejoras y correcciones disponibles en la nueva versión."
                            : releaseNotes;

                    runOnUiThread(() -> showUpdateDialog(finalTag, finalNotes, finalApkUrl));
                }
            } catch (Exception ignored) {
                // Si no hay conexión o aún no hay Releases publicados, no molesta al usuario
            }
        }).start();
    }

    private String getCurrentVersionName() {
        try {
            PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pInfo.versionName != null ? pInfo.versionName : "1.0";
        } catch (Exception e) {
            return "1.0";
        }
    }

    private boolean isNewerVersion(String remoteTag, String localVersion) {
        String r = remoteTag.replaceAll("^[vV]", "").trim();
        String l = localVersion.replaceAll("^[vV]", "").trim();
        if (r.isEmpty() || r.equals(l)) return false;

        String[] rParts = r.split("\\.");
        String[] lParts = l.split("\\.");
        int maxLen = Math.max(rParts.length, lParts.length);
        for (int i = 0; i < maxLen; i++) {
            int rNum = 0;
            int lNum = 0;
            try {
                if (i < rParts.length) rNum = Integer.parseInt(rParts[i].replaceAll("[^0-9]", ""));
            } catch (Exception ignored) {}
            try {
                if (i < lParts.length) lNum = Integer.parseInt(lParts[i].replaceAll("[^0-9]", ""));
            } catch (Exception ignored) {}

            if (rNum > lNum) return true;
            if (rNum < lNum) return false;
        }
        return false;
    }

    private void showUpdateDialog(String newVersion, String notes, String downloadUrl) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle("Nueva versión disponible (" + newVersion + ")")
                .setMessage(notes + "\n\nPulsa Actualizar para descargar e instalar la nueva versión de RANO MAX.")
                .setCancelable(false)
                .setPositiveButton("Actualizar", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl));
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "No se pudo abrir la descarga", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Más tarde", (dialog, which) -> dialog.dismiss())
                .show();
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
            if (urlStr.contains("api.github.com")) {
                conn.setRequestProperty("User-Agent", "RanoMax-Android");
                conn.setRequestProperty("Accept", "application/vnd.github+json");
            } else {
                conn.setRequestProperty("User-Agent", "IPTVSmartersPro/3.1.5 (Android)");
                conn.setRequestProperty("Accept", "*/*");
            }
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
