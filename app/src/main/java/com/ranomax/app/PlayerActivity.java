package com.ranomax.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.RendererDiscoverer;
import org.videolan.libvlc.RendererItem;
import org.videolan.libvlc.util.VLCVideoLayout;
import java.util.ArrayList;
import java.util.List;

public class PlayerActivity extends AppCompatActivity {

    private LibVLC libVLC;
    private MediaPlayer mediaPlayer;
    private VLCVideoLayout videoLayout;
    private LinearLayout topBar;
    private TextView indicatorText;
    private ImageButton playPauseBtn;

    private AudioManager audioManager;
    private int maxVolume;
    private float startY = 0f;
    private float startX = 0f;
    private int startVolume = 0;
    private float startBrightness = 0.5f;
    private boolean isDragging = false;
    private boolean controlsVisible = true;
    private long lastTapTime = 0L;

    private String streamUrl = "";
    private String videoTitle = "RANO MAX";

    // Buscador de televisores / Chromecast integrado en LibVLC
    private final List<RendererDiscoverer> discoverers = new ArrayList<>();
    private final List<RendererItem> foundRenderers = new ArrayList<>();
    private RendererItem activeRenderer = null;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideControlsRunnable = () -> {
        if (topBar != null && mediaPlayer != null && mediaPlayer.isPlaying()) {
            topBar.setVisibility(View.GONE);
            controlsVisible = false;
        }
    };
    private final Runnable hideIndicatorRunnable = () -> {
        if (indicatorText != null) indicatorText.setVisibility(View.GONE);
    };

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUI();

        streamUrl = getIntent().getStringExtra("url");
        String t = getIntent().getStringExtra("title");
        if (t != null && !t.trim().isEmpty()) videoTitle = t;

        if (streamUrl == null || streamUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL del vídeo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        // Vista de vídeo VLC
        videoLayout = new VLCVideoLayout(this);
        root.addView(videoLayout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // Indicador flotante de Brillo / Volumen en el centro
        indicatorText = new TextView(this);
        indicatorText.setTextColor(Color.WHITE);
        indicatorText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        indicatorText.setTypeface(null, Typeface.BOLD);
        indicatorText.setPadding(dp(20), dp(12), dp(20), dp(12));
        GradientDrawable indBg = new GradientDrawable();
        indBg.setColor(0xBB000000);
        indBg.setCornerRadius(dp(24));
        indicatorText.setBackground(indBg);
        indicatorText.setVisibility(View.GONE);
        root.addView(indicatorText, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        ));

        // Barra superior (Atrás + Título + Play/Pausa + Enviar a TV)
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(14), dp(12), dp(14), dp(12));
        topBar.setBackgroundColor(0xAA000000);

        ImageButton backBtn = new ImageButton(this);
        backBtn.setImageResource(android.R.drawable.ic_media_previous);
        backBtn.setBackgroundColor(Color.TRANSPARENT);
        backBtn.setColorFilter(Color.WHITE);
        backBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView titleView = new TextView(this);
        titleView.setText(videoTitle);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setSingleLine(true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        );
        titleParams.leftMargin = dp(8);
        titleParams.rightMargin = dp(8);
        topBar.addView(titleView, titleParams);

        playPauseBtn = new ImageButton(this);
        playPauseBtn.setImageResource(android.R.drawable.ic_media_pause);
        playPauseBtn.setBackgroundColor(Color.TRANSPARENT);
        playPauseBtn.setColorFilter(Color.WHITE);
        playPauseBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        topBar.addView(playPauseBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        // Botón Enviar señal a TV (buscador Wi-Fi integrado)
        TextView castBtn = new TextView(this);
        castBtn.setText("📺 TV");
        castBtn.setTextColor(Color.WHITE);
        castBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        castBtn.setTypeface(null, Typeface.BOLD);
        castBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable castBg = new GradientDrawable();
        castBg.setColor(0xFF4F8CFF);
        castBg.setCornerRadius(dp(20));
        castBtn.setBackground(castBg);
        castBtn.setOnClickListener(v -> showCastDialog());
        LinearLayout.LayoutParams castParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        castParams.leftMargin = dp(8);
        topBar.addView(castBtn, castParams);

        root.addView(topBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
        ));

        // Capa táctil invisible para gestos de brillo (izquierda) y volumen (derecha)
        View touchLayer = new View(this);
        touchLayer.setOnTouchListener(this::handleTouch);
        root.addView(touchLayer, 1, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        setContentView(root);

        // Iniciar LibVLC
        ArrayList<String> args = new ArrayList<>();
        args.add("--network-caching=1500");
        libVLC = new LibVLC(this, args);
        mediaPlayer = new MediaPlayer(libVLC);
        mediaPlayer.attachViews(videoLayout, null, false, false);

        Media media = new Media(libVLC, Uri.parse(streamUrl));
        media.setHWDecoderEnabled(true, false);
        mediaPlayer.setMedia(media);
        media.release();
        mediaPlayer.play();

        startRendererDiscovery();
        scheduleHideControls();
    }

    private void startRendererDiscovery() {
        try {
            RendererDiscoverer.Description[] list = RendererDiscoverer.list(libVLC);
            if (list == null) return;
            for (RendererDiscoverer.Description desc : list) {
                RendererDiscoverer discoverer = new RendererDiscoverer(libVLC, desc.name);
                discoverer.setEventListener(event -> {
                    if (event.type == RendererDiscoverer.Event.ItemAdded) {
                        RendererItem item = event.getItem();
                        if (item != null && !containsRenderer(item)) {
                            item.retain();
                            runOnUiThread(() -> foundRenderers.add(item));
                        }
                    } else if (event.type == RendererDiscoverer.Event.ItemDeleted) {
                        RendererItem item = event.getItem();
                        if (item != null) {
                            runOnUiThread(() -> removeRenderer(item));
                        }
                    }
                });
                discoverer.start();
                discoverers.add(discoverer);
            }
        } catch (Exception ignored) {
        }
    }

    private boolean containsRenderer(RendererItem target) {
        for (RendererItem item : foundRenderers) {
            if (item.name != null && item.name.equals(target.name)) return true;
        }
        return false;
    }

    private void removeRenderer(RendererItem target) {
        for (int i = foundRenderers.size() - 1; i >= 0; i--) {
            RendererItem item = foundRenderers.get(i);
            if (item.name != null && item.name.equals(target.name)) {
                item.release();
                foundRenderers.remove(i);
            }
        }
    }

    private void stopRendererDiscovery() {
        for (RendererDiscoverer d : discoverers) {
            try {
                d.stop();
                d.release();
            } catch (Exception ignored) {
            }
        }
        discoverers.clear();
        for (RendererItem item : foundRenderers) {
            try {
                item.release();
            } catch (Exception ignored) {
            }
        }
        foundRenderers.clear();
    }

    private void showCastDialog() {
        List<String> options = new ArrayList<>();
        final int rendererCount = foundRenderers.size();

        for (RendererItem item : foundRenderers) {
            boolean isCurrent = activeRenderer != null && activeRenderer.name.equals(item.name);
            String label = "📺 " + (item.displayName != null ? item.displayName : item.name);
            if (isCurrent) label += " (Conectado)";
            options.add(label);
        }

        if (activeRenderer != null) {
            options.add("📱 Volver a este móvil");
        }
        options.add("↗ Abrir en otra app (VLC / Web Video Cast)");

        String title = rendererCount > 0
                ? "Enviar señal a la TV"
                : "Sin TVs Cast detectadas en tu Wi-Fi";

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which < rendererCount) {
                        RendererItem selected = foundRenderers.get(which);
                        activeRenderer = selected;
                        mediaPlayer.setRenderer(selected);
                        showIndicator("📺 Enviando a " + selected.displayName);
                    } else if (activeRenderer != null && which == rendererCount) {
                        activeRenderer = null;
                        mediaPlayer.setRenderer(null);
                        showIndicator("📱 Reproduciendo en el móvil");
                    } else {
                        openExternalCast();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void openExternalCast() {
        try {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                playPauseBtn.setImageResource(android.R.drawable.ic_media_play);
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.parse(streamUrl), "video/*");
            intent.putExtra("title", videoTitle);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "Enviar / reproducir en…"));
        } catch (Exception e) {
            Toast.makeText(this, "No se encontró una app para enviar a la TV", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean handleTouch(View v, MotionEvent event) {
        int width = v.getWidth();
        int height = v.getHeight();
        if (width == 0 || height == 0) return true;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                isDragging = false;
                startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                startBrightness = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                return true;

            case MotionEvent.ACTION_MOVE:
                float deltaY = startY - event.getY();
                if (Math.abs(deltaY) > dp(16)) {
                    isDragging = true;
                    float ratio = deltaY / (height * 0.7f);
                    if (startX < width / 2f) {
                        float newBrightness = Math.max(0.02f, Math.min(1.0f, startBrightness + ratio));
                        WindowManager.LayoutParams params = getWindow().getAttributes();
                        params.screenBrightness = newBrightness;
                        getWindow().setAttributes(params);
                        showIndicator("☀ Brillo: " + Math.round(newBrightness * 100) + "%");
                    } else {
                        int newVol = Math.max(0, Math.min(maxVolume, startVolume + Math.round(ratio * maxVolume)));
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0);
                        int pct = Math.round((newVol * 100f) / Math.max(1, maxVolume));
                        showIndicator("🔊 Volumen: " + pct + "%");
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (!isDragging) {
                    long now = System.currentTimeMillis();
                    if (now - lastTapTime < 280) {
                        togglePlayPause();
                    } else {
                        toggleControls();
                    }
                    lastTapTime = now;
                }
                return true;
        }
        return false;
    }

    private void showIndicator(String text) {
        indicatorText.setText(text);
        indicatorText.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideIndicatorRunnable);
        handler.postDelayed(hideIndicatorRunnable, 900);
    }

    private void toggleControls() {
        controlsVisible = !controlsVisible;
        topBar.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
        if (controlsVisible) {
            scheduleHideControls();
            hideSystemUI();
        }
    }

    private void scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
        handler.postDelayed(hideControlsRunnable, 3500);
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            playPauseBtn.setImageResource(android.R.drawable.ic_media_play);
            handler.removeCallbacks(hideControlsRunnable);
            topBar.setVisibility(View.VISIBLE);
            controlsVisible = true;
        } else {
            mediaPlayer.play();
            playPauseBtn.setImageResource(android.R.drawable.ic_media_pause);
            scheduleHideControls();
        }
    }

    private void hideSystemUI() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacksAndMessages(null);
        stopRendererDiscovery();
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.detachViews();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) mediaPlayer.release();
        if (libVLC != null) libVLC.release();
    }
}
