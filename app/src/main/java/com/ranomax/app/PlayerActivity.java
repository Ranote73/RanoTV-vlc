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
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.RendererDiscoverer;
import org.videolan.libvlc.RendererItem;
import org.videolan.libvlc.util.VLCVideoLayout;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PlayerActivity extends AppCompatActivity {

    private static final int COLOR_NAVY_BAR = 0xCC060B19;
    private static final int COLOR_NAVY_IND = 0xDD060B19;
    private static final int COLOR_MOVISTAR_BLUE = 0xFF00A9E0;
    private static final int COLOR_DARK_TEXT = 0xFF04101E;
    private static final int COLOR_PILL_SOFT = 0x33FFFFFF;

    private LibVLC libVLC;
    private MediaPlayer mediaPlayer;
    private VLCVideoLayout videoLayout;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private TextView indicatorText;
    private TextView txtCurrentTime;
    private TextView txtTotalTime;
    private SeekBar seekBar;
    private ImageButton playPauseBtn;
    private TextView bottomPlayBtn;
    private TextView aspectBtn;

    private AudioManager audioManager;
    private int maxVolume;
    private float startY = 0f;
    private float startX = 0f;
    private int startVolume = 0;
    private float startBrightness = 0.5f;
    private boolean isDragging = false;
    private boolean isSeeking = false;
    private boolean controlsVisible = true;
    private long lastTapTime = 0L;
    private int aspectMode = 0; // 0: Ajustar, 1: Llenar, 2: 16:9

    private String streamUrl = "";
    private String videoTitle = "RANO MAX";
    private String itemId = "";
    private String serverBase = "";
    private String apiToken = "";
    private long startPosMs = 0L;
    private long lastKnownPosMs = 0L;
    private long lastKnownLenMs = 0L;
    private boolean hasSeekedToStart = false;
    private boolean progressReported = false;

    private final List<RendererDiscoverer> discoverers = new ArrayList<>();
    private final List<RendererItem> foundRenderers = new ArrayList<>();
    private RendererItem activeRenderer = null;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideControlsRunnable = () -> {
        if (mediaPlayer != null && mediaPlayer.isPlaying() && !isSeeking) {
            if (topBar != null) topBar.setVisibility(View.GONE);
            if (bottomBar != null) bottomBar.setVisibility(View.GONE);
            controlsVisible = false;
        }
    };
    private final Runnable hideIndicatorRunnable = () -> {
        if (indicatorText != null) indicatorText.setVisibility(View.GONE);
    };
    private final Runnable updateProgressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && !isSeeking) {
                long length = mediaPlayer.getLength();
                long time = mediaPlayer.getTime();
                if (time > 0) lastKnownPosMs = time;
                if (length > 0) lastKnownLenMs = length;

                if (!hasSeekedToStart && startPosMs > 5000 && length > 0) {
                    hasSeekedToStart = true;
                    mediaPlayer.setTime(startPosMs);
                    showIndicator("⏱ Reanudando en " + formatTime(startPosMs));
                }
                if (txtCurrentTime != null && time >= 0) {
                    txtCurrentTime.setText(formatTime(time));
                }
                if (txtTotalTime != null && length > 0) {
                    txtTotalTime.setText(formatTime(length));
                    if (seekBar != null) {
                        int progress = (int) ((time * 1000L) / length);
                        seekBar.setProgress(Math.max(0, Math.min(1000, progress)));
                    }
                }
                syncPlayPauseIcons(mediaPlayer.isPlaying());
            }
            handler.postDelayed(this, 500);
        }
    };

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    private TextView makePillButton(String label, int bgColor, int textColor) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        tv.setFocusable(true);
        tv.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(20));
        tv.setBackground(bg);
        return tv;
    }

    private String formatTime(long millis) {
        if (millis <= 0) return "00:00:00";
        long totalSeconds = millis / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUI();

        streamUrl = getIntent().getStringExtra("url");
        String t = getIntent().getStringExtra("title");
        if (t != null && !t.trim().isEmpty()) videoTitle = t;
        itemId = getIntent().getStringExtra("itemId");
        serverBase = getIntent().getStringExtra("serverBase");
        apiToken = getIntent().getStringExtra("apiToken");
        startPosMs = getIntent().getLongExtra("startSec", 0L) * 1000L;

        if (streamUrl == null || streamUrl.isEmpty()) {
            Toast.makeText(this, "No se recibió la URL del vídeo", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Si el enlace viene de un .strm de búsqueda (ranomax://search/...), abrimos SearchActivity
        if (streamUrl.startsWith("ranomax://search/")) {
            String query = streamUrl.replace("ranomax://search/", "").trim();
            Intent searchIntent = new Intent(this, SearchActivity.class);
            searchIntent.putExtra("query", query);
            startActivity(searchIntent);
            finish();
            return;
        }

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        videoLayout = new VLCVideoLayout(this);
        root.addView(videoLayout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        View touchLayer = new View(this);
        touchLayer.setBackgroundColor(Color.TRANSPARENT);
        touchLayer.setOnTouchListener(this::handleTouch);
        root.addView(touchLayer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        indicatorText = new TextView(this);
        indicatorText.setTextColor(Color.WHITE);
        indicatorText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        indicatorText.setTypeface(null, Typeface.BOLD);
        indicatorText.setPadding(dp(20), dp(12), dp(20), dp(12));
        GradientDrawable indBg = new GradientDrawable();
        indBg.setColor(COLOR_NAVY_IND);
        indBg.setStroke(dp(1), COLOR_MOVISTAR_BLUE);
        indBg.setCornerRadius(dp(24));
        indicatorText.setBackground(indBg);
        indicatorText.setVisibility(View.GONE);
        root.addView(indicatorText, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        ));

        // ===== BARRA SUPERIOR =====
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(14), dp(12), dp(14), dp(12));
        topBar.setBackgroundColor(COLOR_NAVY_BAR);

        ImageButton backBtn = new ImageButton(this);
        backBtn.setImageResource(android.R.drawable.ic_media_previous);
        backBtn.setBackgroundColor(Color.TRANSPARENT);
        backBtn.setColorFilter(Color.WHITE);
        backBtn.setFocusable(true);
        backBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        backBtn.setOnClickListener(v -> returnProgressAndFinish());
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

        aspectBtn = makePillButton("📐 Ajustar", COLOR_PILL_SOFT, Color.WHITE);
        aspectBtn.setOnClickListener(v -> cycleAspectRatio());
        LinearLayout.LayoutParams aspectParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        aspectParams.rightMargin = dp(8);
        topBar.addView(aspectBtn, aspectParams);

        playPauseBtn = new ImageButton(this);
        playPauseBtn.setImageResource(android.R.drawable.ic_media_pause);
        playPauseBtn.setBackgroundColor(Color.TRANSPARENT);
        playPauseBtn.setColorFilter(Color.WHITE);
        playPauseBtn.setFocusable(true);
        playPauseBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        topBar.addView(playPauseBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView castBtn = makePillButton("📺 TV", COLOR_MOVISTAR_BLUE, COLOR_DARK_TEXT);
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

        // ===== BARRA INFERIOR =====
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setPadding(dp(16), dp(12), dp(16), dp(16));
        bottomBar.setBackgroundColor(COLOR_NAVY_BAR);

        LinearLayout progressRow = new LinearLayout(this);
        progressRow.setOrientation(LinearLayout.HORIZONTAL);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);

        txtCurrentTime = new TextView(this);
        txtCurrentTime.setText("00:00:00");
        txtCurrentTime.setTextColor(Color.WHITE);
        txtCurrentTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        txtCurrentTime.setMinWidth(dp(64));
        progressRow.addView(txtCurrentTime);

        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setFocusable(true);
        seekBar.getProgressDrawable().setColorFilter(COLOR_MOVISTAR_BLUE, android.graphics.PorterDuff.Mode.SRC_IN);
        seekBar.getThumb().setColorFilter(COLOR_MOVISTAR_BLUE, android.graphics.PorterDuff.Mode.SRC_IN);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null) {
                    long len = mediaPlayer.getLength();
                    if (len > 0) {
                        txtCurrentTime.setText(formatTime((len * progress) / 1000L));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                isSeeking = true;
                handler.removeCallbacks(hideControlsRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                isSeeking = false;
                if (mediaPlayer != null) {
                    long len = mediaPlayer.getLength();
                    if (len > 0) {
                        long target = (len * sb.getProgress()) / 1000L;
                        mediaPlayer.setTime(target);
                        lastKnownPosMs = target;
                        showIndicator("⏱ " + formatTime(target));
                    }
                }
                scheduleHideControls();
            }
        });
        progressRow.addView(seekBar, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ));

        txtTotalTime = new TextView(this);
        txtTotalTime.setText("00:00:00");
        txtTotalTime.setTextColor(Color.WHITE);
        txtTotalTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        txtTotalTime.setGravity(Gravity.END);
        txtTotalTime.setMinWidth(dp(64));
        progressRow.addView(txtTotalTime);

        bottomBar.addView(progressRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout controlsRow = new LinearLayout(this);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        rowParams.topMargin = dp(10);

        TextView rewBtn = makePillButton("⏪ 10s", COLOR_PILL_SOFT, Color.WHITE);
        rewBtn.setOnClickListener(v -> seekBy(-10000));
        LinearLayout.LayoutParams btnSpace = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        btnSpace.rightMargin = dp(8);
        controlsRow.addView(rewBtn, btnSpace);

        bottomPlayBtn = makePillButton("⏸ Pausa", COLOR_MOVISTAR_BLUE, COLOR_DARK_TEXT);
        bottomPlayBtn.setOnClickListener(v -> togglePlayPause());
        LinearLayout.LayoutParams playSpace = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        playSpace.rightMargin = dp(8);
        controlsRow.addView(bottomPlayBtn, playSpace);

        TextView fwdBtn = makePillButton("10s ⏩", COLOR_PILL_SOFT, Color.WHITE);
        fwdBtn.setOnClickListener(v -> seekBy(10000));
        LinearLayout.LayoutParams fwdSpace = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        fwdSpace.rightMargin = dp(14);
        controlsRow.addView(fwdBtn, fwdSpace);

        TextView audioBtn = makePillButton("🔊 Audio", COLOR_PILL_SOFT, Color.WHITE);
        audioBtn.setOnClickListener(v -> showAudioTrackDialog());
        LinearLayout.LayoutParams audSpace = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        audSpace.rightMargin = dp(8);
        controlsRow.addView(audioBtn, audSpace);

        TextView subBtn = makePillButton("CC Subs", COLOR_PILL_SOFT, Color.WHITE);
        subBtn.setOnClickListener(v -> showSubtitleTrackDialog());
        controlsRow.addView(subBtn);

        bottomBar.addView(controlsRow, rowParams);

        root.addView(bottomBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
        ));

        setContentView(root);

        ArrayList<String> args = new ArrayList<>();
        args.add("--network-caching=2000");
        args.add("--file-caching=2000");
        args.add("--live-caching=2000");
        args.add("--drop-late-frames");
        args.add("--skip-frames");
        libVLC = new LibVLC(this, args);
        mediaPlayer = new MediaPlayer(libVLC);
        mediaPlayer.attachViews(videoLayout, null, false, true);

        mediaPlayer.setEventListener(event -> {
            if (event.type == MediaPlayer.Event.EncounteredError) {
                runOnUiThread(() -> {
                    String cleanQuery = videoTitle.replace("·", " ").replaceAll("(?i)episodio\\s*\\d+", "").trim();
                    if (cleanQuery.isEmpty()) cleanQuery = videoTitle;
                    Toast.makeText(this, "Buscando en servidores externos: " + cleanQuery, Toast.LENGTH_SHORT).show();
                    Intent searchIntent = new Intent(PlayerActivity.this, SearchActivity.class);
                    searchIntent.putExtra("query", cleanQuery);
                    startActivity(searchIntent);
                    finish();
                });
            }
        });

        Media media = new Media(libVLC, Uri.parse(streamUrl));
        media.setHWDecoderEnabled(true, true);
        mediaPlayer.setMedia(media);
        media.release();
        mediaPlayer.play();

        startRendererDiscovery();
        scheduleHideControls();
        handler.post(updateProgressRunnable);
    }

    private void cycleAspectRatio() {
        if (mediaPlayer == null) return;
        aspectMode = (aspectMode + 1) % 3;
        if (aspectMode == 0) {
            mediaPlayer.setVideoScale(MediaPlayer.ScaleType.SURFACE_BEST_FIT);
            aspectBtn.setText("📐 Ajustar");
            showIndicator("📐 Ajustar");
        } else if (aspectMode == 1) {
            mediaPlayer.setVideoScale(MediaPlayer.ScaleType.SURFACE_FILL);
            aspectBtn.setText("📐 Llenar");
            showIndicator("📐 Llenar pantalla");
        } else {
            mediaPlayer.setVideoScale(MediaPlayer.ScaleType.SURFACE_16_9);
            aspectBtn.setText("📐 16:9");
            showIndicator("📐 Formato 16:9");
        }
        scheduleHideControls();
    }

    private void reportStoppedProgressToJellyfin(long posMs) {
        if (progressReported) return;
        if (itemId == null || itemId.isEmpty() || serverBase == null || serverBase.isEmpty() || apiToken == null || apiToken.isEmpty()) {
            return;
        }
        if (posMs < 5000) return;
        progressReported = true;
        final long ticks = posMs * 10000L;
        final String endpoint = serverBase.replaceAll("/+$", "") + "/Sessions/Playing/Stopped";
        new Thread(() -> {
            try {
                URL url = new URL(endpoint);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("X-Emby-Token", apiToken);
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setDoOutput(true);
                String json = "{\"ItemId\":\"" + itemId + "\",\"PositionTicks\":" + ticks + ",\"IsPaused\":true}";
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(json.getBytes(StandardCharsets.UTF_8));
                }
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void returnProgressAndFinish() {
        if (mediaPlayer != null) {
            long t = mediaPlayer.getTime();
            long l = mediaPlayer.getLength();
            if (t > 0) lastKnownPosMs = t;
            if (l > 0) lastKnownLenMs = l;
        }
        reportStoppedProgressToJellyfin(lastKnownPosMs);
        Intent data = new Intent();
        data.putExtra("itemId", itemId != null ? itemId : "");
        data.putExtra("seconds", lastKnownPosMs / 1000L);
        data.putExtra("duration", lastKnownLenMs / 1000L);
        setResult(RESULT_OK, data);
        finish();
    }

    @Override
    public void onBackPressed() {
        returnProgressAndFinish();
    }

    private void seekBy(long deltaMs) {
        if (mediaPlayer == null) return;
        long current = mediaPlayer.getTime();
        long length = mediaPlayer.getLength();
        long target = current + deltaMs;
        if (target < 0) target = 0;
        if (length > 0 && target > length) target = length;
        mediaPlayer.setTime(target);
        lastKnownPosMs = target;
        showIndicator((deltaMs < 0 ? "⏪ " : "⏩ ") + formatTime(target));
        showControls();
    }

    private void showAudioTrackDialog() {
        if (mediaPlayer == null) return;
        handler.removeCallbacks(hideControlsRunnable);
        MediaPlayer.TrackDescription[] tracks = mediaPlayer.getAudioTracks();
        if (tracks == null || tracks.length == 0) {
            Toast.makeText(this, "No hay pistas de audio disponibles", Toast.LENGTH_SHORT).show();
            scheduleHideControls();
            return;
        }
        int currentId = mediaPlayer.getAudioTrack();
        String[] labels = new String[tracks.length];
        int checked = 0;
        for (int i = 0; i < tracks.length; i++) {
            labels[i] = tracks[i].name;
            if (tracks[i].id == currentId) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Seleccionar Audio")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    mediaPlayer.setAudioTrack(tracks[which].id);
                    showIndicator("🔊 " + tracks[which].name);
                    dialog.dismiss();
                    scheduleHideControls();
                })
                .setNegativeButton("Cancelar", (d, w) -> scheduleHideControls())
                .show();
    }

    private void showSubtitleTrackDialog() {
        if (mediaPlayer == null) return;
        handler.removeCallbacks(hideControlsRunnable);
        MediaPlayer.TrackDescription[] tracks = mediaPlayer.getSpuTracks();
        if (tracks == null || tracks.length == 0) {
            Toast.makeText(this, "No hay subtítulos disponibles", Toast.LENGTH_SHORT).show();
            scheduleHideControls();
            return;
        }
        int currentId = mediaPlayer.getSpuTrack();
        String[] labels = new String[tracks.length];
        int checked = 0;
        for (int i = 0; i < tracks.length; i++) {
            labels[i] = tracks[i].name;
            if (tracks[i].id == currentId) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Seleccionar Subtítulos")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    mediaPlayer.setSpuTrack(tracks[which].id);
                    showIndicator("CC " + tracks[which].name);
                    dialog.dismiss();
                    scheduleHideControls();
                })
                .setNegativeButton("Cancelar", (d, w) -> scheduleHideControls())
                .show();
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
            try { d.stop(); d.release(); } catch (Exception ignored) {}
        }
        discoverers.clear();
        for (RendererItem item : foundRenderers) {
            try { item.release(); } catch (Exception ignored) {}
        }
        foundRenderers.clear();
    }

    private void showCastDialog() {
        handler.removeCallbacks(hideControlsRunnable);
        List<String> options = new ArrayList<>();
        final int rendererCount = foundRenderers.size();

        for (RendererItem item : foundRenderers) {
            boolean isCurrent = activeRenderer != null && activeRenderer.name.equals(item.name);
            String label = "📺 " + (item.displayName != null ? item.displayName : item.name);
            if (isCurrent) label += " (Conectado)";
            options.add(label);
        }
        if (activeRenderer != null) options.add("📱 Volver a este móvil");
        options.add("↗ Abrir en otra app (VLC / Web Video Cast)");

        String title = rendererCount > 0 ? "Enviar señal a la TV" : "Sin TVs Cast detectadas en tu Wi-Fi";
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
                    scheduleHideControls();
                })
                .setNegativeButton("Cancelar", (d, w) -> scheduleHideControls())
                .show();
    }

    private void openExternalCast() {
        try {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                syncPlayPauseIcons(false);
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
                        float tapX = event.getX();
                        if (tapX < width * 0.33f) {
                            seekBy(-10000);
                        } else if (tapX > width * 0.67f) {
                            seekBy(10000);
                        } else {
                            togglePlayPause();
                        }
                    } else {
                        toggleControls();
                    }
                    lastTapTime = now;
                }
                return true;
        }
        return false;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            togglePlayPause();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
            seekBy(-10000);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            seekBy(10000);
            return true;
        }
        if (!controlsVisible) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { seekBy(-10000); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { seekBy(10000); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                showControls();
                return true;
            }
        } else {
            scheduleHideControls();
        }
        return super.onKeyDown(keyCode, event);
    }

    private void showIndicator(String text) {
        indicatorText.setText(text);
        indicatorText.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideIndicatorRunnable);
        handler.postDelayed(hideIndicatorRunnable, 900);
    }

    private void showControls() {
        controlsVisible = true;
        if (topBar != null) topBar.setVisibility(View.VISIBLE);
        if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
        scheduleHideControls();
        hideSystemUI();
    }

    private void toggleControls() {
        if (controlsVisible) {
            controlsVisible = false;
            if (topBar != null) topBar.setVisibility(View.GONE);
            if (bottomBar != null) bottomBar.setVisibility(View.GONE);
            handler.removeCallbacks(hideControlsRunnable);
        } else {
            showControls();
        }
    }

    private void scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
        handler.postDelayed(hideControlsRunnable, 4000);
    }

    private void syncPlayPauseIcons(boolean isPlaying) {
        if (playPauseBtn != null) {
            playPauseBtn.setImageResource(isPlaying
                    ? android.R.drawable.ic_media_pause
                    : android.R.drawable.ic_media_play);
        }
        if (bottomPlayBtn != null) {
            bottomPlayBtn.setText(isPlaying ? "⏸ Pausa" : "▶ Play");
        }
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            syncPlayPauseIcons(false);
            handler.removeCallbacks(hideControlsRunnable);
            if (topBar != null) topBar.setVisibility(View.VISIBLE);
            if (bottomBar != null) bottomBar.setVisibility(View.VISIBLE);
            controlsVisible = true;
        } else {
            mediaPlayer.play();
            syncPlayPauseIcons(true);
            showControls();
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
            long pos = mediaPlayer.getTime();
            if (pos > 0) lastKnownPosMs = pos;
            reportStoppedProgressToJellyfin(lastKnownPosMs);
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
