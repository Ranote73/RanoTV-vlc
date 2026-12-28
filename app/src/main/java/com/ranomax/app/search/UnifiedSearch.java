package com.ranomax.app.search;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class UnifiedSearch {

    // --- 1. Modelo de resultado común ---
    public static class StreamSource {
        public final String serverName;
        public final String title;
        public final String url;
        public final String quality;
        public final Map<String, String> headers = new HashMap<>();

        public StreamSource(String serverName, String title, String url, String quality) {
            this.serverName = serverName;
            this.title = title;
            this.url = url;
            this.quality = quality;
        }
    }

    // --- 2. Interfaz común para cualquier fuente ---
    public interface StreamProvider {
        String getName();
        List<StreamSource> search(String query);
    }

    // --- 3. Callback para recibir resultados en tu Activity ---
    public interface Callback {
        void onResults(String providerName, List<StreamSource> sources);
        void onError(String providerName, Exception e);
    }

    private final List<StreamProvider> providers = new ArrayList<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void addProvider(StreamProvider provider) {
        synchronized (providers) {
            providers.add(provider);
        }
    }

    public void clearProviders() {
        synchronized (providers) {
            providers.clear();
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    // --- 4. Carga dinámica desde tu sources.json en GitHub ---
    public void loadFromGitHubJson(String rawJsonUrl, Runnable onReady) {
        executor.submit(() -> {
            try {
                String response = httpGet(rawJsonUrl, 8000);
                JSONObject root = new JSONObject(response);
                JSONArray array = root.optJSONArray("providers");
                if (array == null) return;

                List<StreamProvider> loaded = new ArrayList<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item == null || !item.optBoolean("enabled", true)) continue;

                    String type = item.optString("type", "");
                    String name = item.optString("name", "Servidor");
                    String url = item.optString("url", "");

                    if ("archive_org".equalsIgnoreCase(type)) {
                        loaded.add(new ArchiveOrgProvider(name));
                    } else if ("m3u".equalsIgnoreCase(type) && !url.isEmpty()) {
                        loaded.add(new M3uProvider(name, url));
                    }
                }

                synchronized (providers) {
                    providers.clear();
                    providers.addAll(loaded);
                }
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (onReady != null) {
                    mainHandler.post(onReady);
                }
            }
        });
    }

    // --- 5. Búsqueda en paralelo en todos los proveedores ---
    public void searchAll(String query, Callback callback) {
        if (query == null || query.trim().isEmpty()) return;
        String cleanQuery = query.trim();

        List<StreamProvider> snapshot;
        synchronized (providers) {
            snapshot = new ArrayList<>(providers);
        }
        for (StreamProvider provider : snapshot) {
            executor.submit(() -> {
                try {
                    List<StreamSource> sources = provider.search(cleanQuery);
                    if (sources != null && !sources.isEmpty()) {
                        mainHandler.post(() -> callback.onResults(provider.getName(), sources));
                    }
                } catch (Exception e) {
                    mainHandler.post(() -> callback.onError(provider.getName(), e));
                }
            });
        }
    }

    // --- Proveedor A: Internet Archive (Dominio público) ---
    public static class ArchiveOrgProvider implements StreamProvider {
        private final String name;

        public ArchiveOrgProvider(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public List<StreamSource> search(String query) {
            List<StreamSource> results = new ArrayList<>();
            try {
                String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
                String searchUrl = "https://archive.org/advancedsearch.php?q=title:(" + encoded
                        + ")+AND+mediatype:(movies)&fl[]=identifier,title&rows=5&output=json";

                JSONObject json = new JSONObject(httpGet(searchUrl, 6000));
                JSONObject response = json.optJSONObject("response");
                if (response == null) return results;
                JSONArray docs = response.optJSONArray("docs");
                if (docs == null) return results;

                for (int i = 0; i < docs.length(); i++) {
                    JSONObject doc = docs.optJSONObject(i);
                    if (doc == null) continue;
                    String id = doc.optString("identifier", "");
                    if (id.isEmpty()) continue;
                    String title = doc.optString("title", query);

                    String mp4Url = findMp4Url(id);
                    if (mp4Url != null) {
                        results.add(new StreamSource(name, title, mp4Url, "SD/HD"));
                    }
                }
            } catch (Exception ignored) {
            }
            return results;
        }

        private String findMp4Url(String identifier) {
            try {
                String metaUrl = "https://archive.org/metadata/" + identifier;
                JSONObject meta = new JSONObject(httpGet(metaUrl, 6000));
                JSONArray files = meta.optJSONArray("files");
                if (files == null) return null;

                for (int i = 0; i < files.length(); i++) {
                    JSONObject file = files.optJSONObject(i);
                    if (file == null) continue;
                    String fileName = file.optString("name", "");
                    if (fileName.toLowerCase(Locale.ROOT).endsWith(".mp4")) {
                        return "https://archive.org/download/" + identifier + "/"
                                + URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20");
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }
    }

    // --- Proveedor B: Listas M3U (ej. iptv-org o tus propias listas) ---
    public static class M3uProvider implements StreamProvider {
        private final String name;
        private final String m3uUrl;
        private List<StreamSource> cachedEntries = null;

        public M3uProvider(String name, String m3uUrl) {
            this.name = name;
            this.m3uUrl = m3uUrl;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public synchronized List<StreamSource> search(String query) {
            List<StreamSource> matches = new ArrayList<>();
            try {
                if (cachedEntries == null) {
                    cachedEntries = parseM3u(httpGet(m3uUrl, 8000));
                }
                String normQuery = normalize(query);
                if (normQuery.isEmpty()) return matches;

                for (StreamSource entry : cachedEntries) {
                    if (normalize(entry.title).contains(normQuery)) {
                        matches.add(entry);
                        if (matches.size() >= 10) break;
                    }
                }
            } catch (Exception ignored) {
            }
            return matches;
        }

        private List<StreamSource> parseM3u(String content) {
            List<StreamSource> list = new ArrayList<>();
            String[] lines = content.split("\\r?\\n");
            String currentTitle = null;

            for (String line : lines) {
                line = line.trim();
                if (line.startsWith("#EXTINF")) {
                    int comma = line.lastIndexOf(',');
                    currentTitle = (comma >= 0 && comma + 1 < line.length())
                            ? line.substring(comma + 1).trim()
                            : "Canal";
                } else if (!line.isEmpty() && !line.startsWith("#") && currentTitle != null) {
                    list.add(new StreamSource(name, currentTitle, line, "Live/VOD"));
                    currentTitle = null;
                }
            }
            return list;
        }
    }

    // --- Utilidades internas ---
    private static String normalize(String text) {
        if (text == null) return "";
        String n = Normalizer.normalize(text, Normalizer.Form.NFD);
        return n.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "RANOMAX/1.0");

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code + " al consultar " + urlStr);
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                return sb.toString();
            }
        } finally {
            conn.disconnect();
        }
    }
}
