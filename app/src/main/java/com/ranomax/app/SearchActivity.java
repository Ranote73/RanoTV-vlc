package com.ranomax.app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.ranomax.app.search.UnifiedSearch;

import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends AppCompatActivity {

    private UnifiedSearch unifiedSearch;
    private final List<UnifiedSearch.StreamSource> allResults = new ArrayList<>();
    private final List<String> displayTitles = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        layout.setBackgroundColor(Color.parseColor("#060B19"));

        EditText searchInput = new EditText(this);
        searchInput.setHint("Buscar película o canal...");
        searchInput.setHintTextColor(Color.parseColor("#88AACC"));
        searchInput.setTextColor(Color.WHITE);
        searchInput.setSingleLine(true);

        Button searchButton = new Button(this);
        searchButton.setText("Buscar en todos los servidores");
        searchButton.setBackgroundColor(Color.parseColor("#00A9E0"));
        searchButton.setTextColor(Color.parseColor("#04101E"));

        ListView resultsList = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, displayTitles);
        resultsList.setAdapter(adapter);

        layout.addView(searchInput);
        layout.addView(searchButton);
        layout.addView(resultsList);
        setContentView(layout);

        unifiedSearch = new UnifiedSearch();
        unifiedSearch.addProvider(new UnifiedSearch.ArchiveOrgProvider("Internet Archive"));
        unifiedSearch.addProvider(new UnifiedSearch.M3uProvider(
                "Canales España",
                "https://iptv-org.github.io/iptv/languages/spa.m3u"
        ));

        searchButton.setOnClickListener(v -> {
            String query = searchInput.getText().toString().trim();
            if (query.isEmpty()) {
                Toast.makeText(this, "Escribe un título primero", Toast.LENGTH_SHORT).show();
                return;
            }

            allResults.clear();
            displayTitles.clear();
            adapter.notifyDataSetChanged();
            Toast.makeText(this, "Buscando...", Toast.LENGTH_SHORT).show();

            unifiedSearch.searchAll(query, new UnifiedSearch.Callback() {
                @Override
                public void onResults(String providerName, List<UnifiedSearch.StreamSource> sources) {
                    for (UnifiedSearch.StreamSource s : sources) {
                        allResults.add(s);
                        displayTitles.add("[" + providerName + "] " + s.title);
                    }
                    adapter.notifyDataSetChanged();
                }

                @Override
                public void onError(String providerName, Exception e) {
                    Log.w("RANOMAX", "Error en " + providerName, e);
                }
            });
        });

        // Al pulsar en un resultado, abre tu PlayerActivity directamente
        resultsList.setOnItemClickListener((parent, view, position, id) -> {
            UnifiedSearch.StreamSource selected = allResults.get(position);
            Intent intent = new Intent(SearchActivity.this, PlayerActivity.class);
            intent.putExtra("url", selected.url);
            intent.putExtra("title", selected.title);
            startActivity(intent);
        });

        // Búsqueda automática si se abre desde otra pantalla (TMDB o Jellyfin) con "query"
        String autoQuery = getIntent().getStringExtra("query");
        if (autoQuery != null && !autoQuery.trim().isEmpty()) {
            searchInput.setText(autoQuery);
            searchButton.performClick();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (unifiedSearch != null) {
            unifiedSearch.shutdown();
        }
    }
}
