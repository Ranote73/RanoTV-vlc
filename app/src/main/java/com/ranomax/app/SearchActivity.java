package com.ranomax.app;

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

        // --- Interfaz simple creada en código (sin XML) ---
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        layout.setBackgroundColor(Color.parseColor("#121212"));

        EditText searchInput = new EditText(this);
        searchInput.setHint("Buscar película o canal...");
        searchInput.setHintTextColor(Color.GRAY);
        searchInput.setTextColor(Color.WHITE);
        searchInput.setSingleLine(true);

        Button searchButton = new Button(this);
        searchButton.setText("Buscar en todos los servidores");

        ListView resultsList = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, displayTitles);
        resultsList.setAdapter(adapter);

        layout.addView(searchInput);
        layout.addView(searchButton);
        layout.addView(resultsList);
        setContentView(layout);

        // --- 1. Inicializar UnifiedSearch y añadir proveedores ---
        unifiedSearch = new UnifiedSearch();
        unifiedSearch.addProvider(new UnifiedSearch.ArchiveOrgProvider("Internet Archive"));
        unifiedSearch.addProvider(new UnifiedSearch.M3uProvider(
                "Canales España",
                "https://iptv-org.github.io/iptv/languages/spa.m3u"
        ));

        // --- 2. Lanzar la búsqueda al pulsar el botón ---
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

        // --- 3. Qué hacer al pulsar en un resultado ---
        resultsList.setOnItemClickListener((parent, view, position, id) -> {
            UnifiedSearch.StreamSource selected = allResults.get(position);
            Toast.makeText(this, "Abriendo: " + selected.title, Toast.LENGTH_SHORT).show();
            Log.d("RANOMAX", "URL elegida: " + selected.url);

            // Aquí conectas selected.url con tu reproductor libVLC:
            // Media media = new Media(libVLC, Uri.parse(selected.url));
            // mediaPlayer.setMedia(media);
            // mediaPlayer.play();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (unifiedSearch != null) {
            unifiedSearch.shutdown();
        }
    }
}
