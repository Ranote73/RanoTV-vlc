package com.ranomax.app;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends AppCompatActivity {

    private static final int COLOR_BG = 0xFF060B19;
    private static final int COLOR_CARD = 0xFF10192D;
    private static final int COLOR_ACCENT = 0xFF00A9E0;

    private static final String IPTV_URL =
            "http://ajfxwes.top:8080/get.php?username=kang&password=71267133&type=m3u_plus&output=m3u8";

    private static final String PREFS_NAME = "RanoMaxIptvFavs";
    private static final String KEY_FAVS = "favorites_json";

    private EditText searchInput;
    private TextView statusText;
    private ListView resultsList;
    private UnifiedSearch unifiedSearch;
    private UnifiedSearch.M3uProvider iptvProvider;

    private final List<UnifiedSearch.StreamSource> fullIptvList = new ArrayList<>();
    private final List<UnifiedSearch.StreamSource> favoriteList = new ArrayList<>();
    private final List<UnifiedSearch.StreamSource> visibleResults = new ArrayList<>();
    private final List<String> displayTitles = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    private String currentFilter = "ALL"; // ALL, FAVS, TV, MOVIES, SERIES
    private Button tabAll, tabFavs, tabTv, tabMovies, tabSeries;

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        loadFavorites();

        unifiedSearch = new UnifiedSearch();
        iptvProvider = new UnifiedSearch.M3uProvider("Mi IPTV", IPTV_URL);

        unifiedSearch.addProvider(iptvProvider);
        unifiedSearch.addProvider(new UnifiedSearch.RtvePlayProvider("RTVE Play"));
        unifiedSearch.addProvider(new UnifiedSearch.ArchiveOrgProvider("Internet Archive"));
        unifiedSearch.addProvider(new UnifiedSearch.M3uProvider(
                "Canales España",
                "https://iptv-org.github.io/iptv/languages/spa.m3u"
        ));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);
        root.setPadding(dp(16), dp(20), dp(16), dp(16));

        TextView header = new TextView(this);
        header.setText("RANO MAX · IPTV y Favoritos");
        header.setTextColor(COLOR_ACCENT);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        header.setTypeface(null, Typeface.BOLD);
        header.setPadding(0, 0, 0, dp(4));
        root.addView(header);

        TextView hint = new TextView(this);
        hint.setText("Mantén pulsado un canal para añadirlo o quitarlo de ⭐ Favoritos");
        hint.setTextColor(0x99FFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setPadding(0, 0, 0, dp(8));
        root.addView(hint);

        searchInput = new EditText(this);
        searchInput.setHint("Filtrar o buscar película, serie o canal...");
        searchInput.setHintTextColor(0x88FFFFFF);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setSingleLine(true);
        searchInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(COLOR_CARD);
        inputBg.setCornerRadius(dp(10));
        searchInput.setBackground(inputBg);
        root.addView(searchInput, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        // Barra de pestañas: ⭐ Favs | Todo | 📡 TV | 🎬 Cine | 📺 Series
        LinearLayout tabsRow = new LinearLayout(this);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        tabsParams.topMargin = dp(10);

        tabFavs = makeTabButton("⭐ Favs");
        tabAll = makeTabButton("Todo");
        tabTv = makeTabButton("📡 TV");
        tabMovies = makeTabButton("🎬 Cine");
        tabSeries = makeTabButton("📺 Series");

        tabFavs.setOnClickListener(v -> applyFilter("FAVS"));
        tabAll.setOnClickListener(v -> applyFilter("ALL"));
        tabTv.setOnClickListener(v -> applyFilter("TV"));
        tabMovies.setOnClickListener(v -> applyFilter("MOVIES"));
        tabSeries.setOnClickListener(v -> applyFilter("SERIES"));

        tabsRow.addView(tabFavs, makeTabLayoutParams());
        tabsRow.addView(tabAll, makeTabLayoutParams());
        tabsRow.addView(tabTv, makeTabLayoutParams());
        tabsRow.addView(tabMovies, makeTabLayoutParams());
        tabsRow.addView(tabSeries, makeTabLayoutParams());
        root.addView(tabsRow, tabsParams);

        Button searchBtn = new Button(this);
        searchBtn.setText("Buscar en todos los servidores");
        searchBtn.setTextColor(0xFF04101E);
        searchBtn.setTypeface(null, Typeface.BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(COLOR_ACCENT);
        btnBg.setCornerRadius(dp(10));
        searchBtn.setBackground(btnBg);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        btnParams.topMargin = dp(10);
        searchBtn.setOnClickListener(v -> runSearch(searchInput.getText().toString()));
        root.addView(searchBtn, btnParams);

        statusText = new TextView(this);
        statusText.setText("Cargando catálogo...");
        statusText.setTextColor(0xCCFFFFFF);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setGravity(Gravity.START);
        statusText.setPadding(0, dp(10), 0, dp(8));
        root.addView(statusText);

        resultsList = new ListView(this);
        resultsList.setDividerHeight(dp(6));
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, displayTitles) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                tv.setPadding(dp(14), dp(14), dp(14), dp(14));
                GradientDrawable itemBg = new GradientDrawable();
                itemBg.setColor(COLOR_CARD);
                itemBg.setCornerRadius(dp(8));
                tv.setBackground(itemBg);
                return tv;
            }
        };
        resultsList.setAdapter(adapter);

        // Pulsación normal: reproducir
        resultsList.setOnItemClickListener((parent, view, position, id) -> {
            UnifiedSearch.StreamSource selected = visibleResults.get(position);
            if (selected.url.contains("rtve.es/play/") && !selected.url.contains(".m3u8") && !selected.url.contains(".mp4")) {
                Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(selected.url));
                startActivity(webIntent);
            } else {
                Intent intent = new Intent(SearchActivity.this, PlayerActivity.class);
                intent.putExtra("url", selected.url);
                intent.putExtra("title", selected.title);
                startActivity(intent);
            }
        });

        // Pulsación larga: añadir o quitar de ⭐ Favoritos
        resultsList.setOnItemLongClickListener((parent, view, position, id) -> {
            UnifiedSearch.StreamSource selected = visibleResults.get(position);
            toggleFavorite(selected);
            return true;
        });

        root.addView(resultsList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        setContentView(root);

        String initialQuery = getIntent().getStringExtra("query");
        if (initialQuery != null && !initialQuery.trim().isEmpty()) {
            searchInput.setText(initialQuery.trim());
            updateTabStyles();
            runSearch(initialQuery.trim());
        } else {
            // Si ya tienes favoritos guardados, te los muestra al instante
            if (!favoriteList.isEmpty()) {
                currentFilter = "FAVS";
                applyFilter("FAVS");
                loadIptvCatalogInBackground();
            } else {
                updateTabStyles();
                loadIptvCatalog();
            }
        }
    }

    private void loadFavorites() {
        favoriteList.clear();
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String raw = prefs.getString(KEY_FAVS, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String t = obj.optString("title", "");
                String u = obj.optString("url", "");
                if (!t.isEmpty() && !u.isEmpty()) {
                    favoriteList.add(new UnifiedSearch.StreamSource(t, u));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void saveFavorites() {
        JSONArray arr = new JSONArray();
        try {
            for (UnifiedSearch.StreamSource s : favoriteList) {
                JSONObject obj = new JSONObject();
                obj.put("title", s.title);
                obj.put("url", s.url);
                arr.put(obj);
            }
        } catch (Exception ignored) {
        }
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(KEY_FAVS, arr.toString())
                .apply();
    }

    private boolean isFavorite(String url) {
        for (UnifiedSearch.StreamSource s : favoriteList) {
            if (s.url.equals(url)) return true;
        }
        return false;
    }

    private void toggleFavorite(UnifiedSearch.StreamSource item) {
        int foundIdx = -1;
        for (int i = 0; i < favoriteList.size(); i++) {
            if (favoriteList.get(i).url.equals(item.url)) {
                foundIdx = i;
                break;
            }
        }
        if (foundIdx >= 0) {
            favoriteList.remove(foundIdx);
            Toast.makeText(this, "Quitado de ⭐ Favoritos", Toast.LENGTH_SHORT).show();
        } else {
            favoriteList.add(0, item);
            Toast.makeText(this, "Añadido a ⭐ Favoritos", Toast.LENGTH_SHORT).show();
        }
        saveFavorites();
        applyFilter(currentFilter);
    }

    private Button makeTabButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        b.setTypeface(null, Typeface.BOLD);
        b.setAllCaps(false);
        b.setPadding(dp(4), dp(8), dp(4), dp(8));
        return b;
    }

    private LinearLayout.LayoutParams makeTabLayoutParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(2), 0, dp(2), 0);
        return p;
    }

    private void updateTabStyles() {
        styleTab(tabFavs, "FAVS".equals(currentFilter));
        styleTab(tabAll, "ALL".equals(currentFilter));
        styleTab(tabTv, "TV".equals(currentFilter));
        styleTab(tabMovies, "MOVIES".equals(currentFilter));
        styleTab(tabSeries, "SERIES".equals(currentFilter));
    }

    private void styleTab(Button btn, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        if (active) {
            bg.setColor(COLOR_ACCENT);
            btn.setTextColor(0xFF04101E);
        } else {
            bg.setColor(COLOR_CARD);
            bg.setStroke(dp(1), 0x44FFFFFF);
            btn.setTextColor(Color.WHITE);
        }
        btn.setBackground(bg);
    }

    private void applyFilter(String filter) {
        currentFilter = filter;
        updateTabStyles();
        String q = searchInput.getText().toString().toLowerCase().trim();

        visibleResults.clear();
        displayTitles.clear();

        List<UnifiedSearch.StreamSource> source = "FAVS".equals(filter) ? favoriteList : fullIptvList;

        for (UnifiedSearch.StreamSource s : source) {
            String u = s.url.toLowerCase();
            boolean isMovie = u.contains("/movie/");
            boolean isSeries = u.contains("/series/");
            boolean isTv = !isMovie && !isSeries;

            boolean matchesTab = "FAVS".equals(filter)
                    || "ALL".equals(filter)
                    || ("TV".equals(filter) && isTv)
                    || ("MOVIES".equals(filter) && isMovie)
                    || ("SERIES".equals(filter) && isSeries);

            boolean matchesQuery = q.isEmpty() || s.title.toLowerCase().contains(q);

            if (matchesTab && matchesQuery) {
                visibleResults.add(s);
                String prefix = isFavorite(s.url) ? "⭐ " : "";
                displayTitles.add(prefix + s.title);
            }
        }
        adapter.notifyDataSetChanged();

        if ("FAVS".equals(filter)) {
            if (visibleResults.isEmpty()) {
                statusText.setText("No tienes favoritos guardados aún. Mantén pulsado cualquier canal para añadirlo.");
            } else {
                statusText.setText("Tus ⭐ Favoritos: " + visibleResults.size() + " canales.");
            }
        } else {
            statusText.setText("Mostrando " + visibleResults.size() + " elementos (" + filter + ").");
        }
    }

    private void loadIptvCatalogInBackground() {
        new Thread(() -> {
            List<UnifiedSearch.StreamSource> found = new ArrayList<>();
            try {
                found = iptvProvider.search("");
            } catch (Exception ignored) {
            }
            List<UnifiedSearch.StreamSource> finalFound = found;
            runOnUiThread(() -> {
                fullIptvList.clear();
                fullIptvList.addAll(finalFound);
                if (!"FAVS".equals(currentFilter)) {
                    applyFilter(currentFilter);
                }
            });
        }).start();
    }

    private void loadIptvCatalog() {
        statusText.setText("Cargando catálogo de Mi IPTV (puede tardar 10-20s)...");
        fullIptvList.clear();
        visibleResults.clear();
        displayTitles.clear();
        adapter.notifyDataSetChanged();

        new Thread(() -> {
            List<UnifiedSearch.StreamSource> found = new ArrayList<>();
            try {
                found = iptvProvider.search("");
            } catch (Exception ignored) {
            }

            List<UnifiedSearch.StreamSource> finalFound = found;
            runOnUiThread(() -> {
                fullIptvList.clear();
                fullIptvList.addAll(finalFound);
                if (finalFound.isEmpty()) {
                    statusText.setText("No se pudo cargar Mi IPTV. Revisa tu conexión o el servidor.");
                } else {
                    applyFilter(currentFilter);
                }
            });
        }).start();
    }

    private void runSearch(String query) {
        String q = query != null ? query.trim() : "";
        if (q.isEmpty()) {
            loadIptvCatalog();
            return;
        }
        statusText.setText("Buscando \"" + q + "\" en todos los servidores...");
        fullIptvList.clear();
        visibleResults.clear();
        displayTitles.clear();
        adapter.notifyDataSetChanged();

        new Thread(() -> {
            List<UnifiedSearch.StreamSource> found = unifiedSearch.searchAll(q);
            runOnUiThread(() -> {
                fullIptvList.clear();
                fullIptvList.addAll(found);
                if (found.isEmpty()) {
                    statusText.setText("No se encontraron resultados para \"" + q + "\".");
                } else {
                    currentFilter = "ALL";
                    applyFilter("ALL");
                }
            });
        }).start();
    }
}
