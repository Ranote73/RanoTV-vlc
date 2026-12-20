package com.ranomax.app;

import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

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

        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new RanoMaxBridge(), "RanoMaxBridge");
        webView.loadUrl("file:///android_asset/index.html");

        setContentView(webView);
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
