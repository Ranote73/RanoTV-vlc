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
            Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
            intent.putExtra("url", videoUrl);
            intent.putExtra("title", title != null ? title : "RANO MAX");
            startActivity(intent);
        }

        @JavascriptInterface
        public void playWithVlcResume(String videoUrl, String title, String itemId, long startSec, String serverBase, String apiToken) {
            Intent intent = new Intent(MainActivity.this, PlayerActivity.class);
            intent.putExtra("url", videoUrl);
            intent.putExtra("title", title != null ? title : "RANO MAX");
            intent.putExtra("itemId", itemId);
            intent.putExtra("startSec", startSec);
            intent.putExtra("serverBase", serverBase);
            intent.putExtra("apiToken", apiToken);
            startActivityForResult(intent, REQ_PLAY_VIDEO);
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
