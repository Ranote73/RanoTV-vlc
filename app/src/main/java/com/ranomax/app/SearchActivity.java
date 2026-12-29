package com.ranomax.app;

import android.content.Intent;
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

import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends AppCompatActivity {

    private static final int COLOR_BG = 0xFF060B19;
    private static final int COLOR_CARD = 0xFF10192D;
    private static final int COLOR_ACCENT = 0xFF00A9E0;

    private EditText searchInput;
    private TextView statusText;
    private ListView resultsList;
    private UnifiedSearch unifiedSearch;
    private final List<UnifiedSearch.StreamSource> allResults = new ArrayList<>();
    private final List<String> displayTitles = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        );
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        unifiedSearch = new UnifiedSearch();

        // 1. Mi IPTV (lista M3U Plus con canales, películas y series)
        unifiedSearch.addProvider(new UnifiedSearch.M3uProvider(
                "Mi IPTV",
                "http://ajfxwes.top:8080/get.php?username=kang&password=71267133&type=m3u_plus&output=m3u8"
        ));

        // 2. RTVE Play (catálogo gratuito de TVE)
        unifiedSearch.addProvider(new UnifiedSearch.RtvePlayProvider("RTVE Play"));

        // 3. Internet Archive (cine clásico y dominio público)
        unifiedSearch.addProvider(new UnifiedSearch.ArchiveOrgProvider("Internet Archive"));

        // 4. Canales TDT España en directo
        unifiedSearch.addProvider(new UnifiedSearch.M3uProvider(
                "Canales España",
                "https://iptv-org.github.io/iptv/languages/spa.m3u"
        ));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(COLOR_BG);
        root.setPadding(dp(16), dp(20), dp(16), dp(16));

        TextView header = new TextView(this);
        header.setText("RANO MAX · Buscador Multi-Servidor");
        header.setTextColor(COLOR_ACCENT);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        header.setTypeface(null, Typeface.BOLD);
        header.setPadding(0, 0, 0, dp(12));
        root.addView(header);

        searchInput = new EditText(this);
        searchInput.setHint("Escribe película, serie o canal...");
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
        statusText.setText("Listo para buscar.");
        statusText.setTextColor(0xCCFFFFFF);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setGravity(Gravity.START);
        statusText.setPadding(0, dp(12), 0, dp(8));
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

        resultsList.setOnItemClickListener((parent, view, position, id) -> {
            UnifiedSearch.StreamSource selected = allResults.get(position);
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

        root.addView(resultsList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
        ));

        setContentView(root);

        String initialQuery = getIntent().getStringExtra("query");
        if (initialQuery != null && !initialQuery.trim().isEmpty()) {
            searchInput.setText(initialQuery.trim());
            runSearch(initialQuery.trim());
        }
    }

    private void runSearch(String query) {
        String q = query != null ? query.trim() : "";
        if (q.isEmpty()) {
            Toast.makeText(this, "Escribe algo para buscar", Toast.LENGTH_SHORT).show();
            return;
        }
        statusText.setText("Buscando \"" + q + "\" en todos los servidores...");
        allResults.clear();
        displayTitles.clear();
        adapter.notifyDataSetChanged();

        new Thread(() -> {
            List<UnifiedSearch.StreamSource> found = unifiedSearch.searchAll(q);
            runOnUiThread(() -> {
                allResults.clear();
                displayTitles.clear();
                allResults.addAll(found);
                for (UnifiedSearch.StreamSource s : found) {
                    displayTitles.add(s.title);
                }
                adapter.notifyDataSetChanged();
                if (found.isEmpty()) {
                    statusText.setText("No se encontraron resultados para \"" + q + "\".");
                } else {
                    statusText.setText("Encontrados " + found.size() + " resultados.");
                }
            });
        }).start();
    }
}
