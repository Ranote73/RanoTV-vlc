package com.ranomax.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class UnifiedSearch {

    public static class StreamSource {
        public final String title;
        public final String url;

        public StreamSource(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    public interface SearchProvider {
        String getName();
        List<StreamSource> search(String query) throws Exception;
    }

    private final List<SearchProvider> providers = new ArrayList<>();

    public void addProvider(SearchProvider provider) {
        providers.add(provider);
    }

    public List<StreamSource> searchAll(String query) {
        List<StreamSource> allResults = Collections.synchronizedList(new ArrayList<>());
        if (query == null || query.trim().isEmpty() || providers.isEmpty()) {
            return new ArrayList<>();
        }

        String q = query.trim();
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(providers.size(), 6));
        List<Future<?>> futures = new ArrayList<>();

        for (SearchProvider provider : providers) {
            futures.add(executor.submit(() -> {
                try {
                    List<StreamSource> partial = provider.search(q);
                    if (partial != null && !partial.isEmpty()) {
                        allResults.addAll(partial);
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        for (Future<?> f : futures) {
            try {
                // Espera máximo 25 segundos por proveedor para listas IPTV grandes
                f.get(25, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                f.cancel(true);
            }
        }
        executor.shutdownNow();
        return new ArrayList<>(allResults);
    }

    private static String httpGet(String urlStr, int connectTimeout, int readTimeout) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "IPTVSmartersPro/3.1.5 (Android)");
            conn.setRequestProperty("Accept", "*/*");
            conn.setConnectTimeout(connectTimeout);
            conn.setReadTimeout(readTimeout);

            int code = conn.getResponseCode();
            // Manejo manual de redirección (http -> https o cambio de puerto)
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
        return null;
    }

    // ===== 1. PROVEEDOR RTVE PLAY =====
    public static class RtvePlayProvider implements SearchProvider {
        private final String name;

        public RtvePlayProvider(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public List<StreamSource> search(String query) throws Exception {
            List<StreamSource> results = new ArrayList<>();
            String encoded = URLEncoder.encode(query.trim(), "UTF-8");
            String apiUrl = "https://www.rtve.es/api/videos.json?search=" + encoded + "&size=10";

            String json = httpGet(apiUrl, 5000, 7000);
            if (json == null || json.isEmpty()) return results;

            JSONObject root = new JSONObject(json);
            JSONObject page = root.optJSONObject("page");
            if (page == null) return results;

            JSONArray items = page.optJSONArray("items");
            if (items == null) return results;

            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;

                String title = item.optString("title", "").trim();
                String videoId = item.optString("id", "").trim();
                if (title.isEmpty() || videoId.isEmpty()) continue;

                String streamUrl = resolveRtveStream(videoId);
                if (streamUrl == null || streamUrl.isEmpty()) {
                    streamUrl = item.optString("htmlUrl", "");
                }

                if (!streamUrl.isEmpty()) {
                    results.add(new StreamSource("[" + name + "] " + title, streamUrl));
                }
            }
            return results;
        }

        private String resolveRtveStream(String videoId) {
            try {
                String detailUrl = "https://www.rtve.es/api/videos/" + videoId + ".json";
                String detailJson = httpGet(detailUrl, 4000, 5000);
                if (detailJson != null && detailJson.contains(".m3u8")) {
                    int m3u8Pos = detailJson.indexOf(".m3u8");
                    int start = detailJson.lastIndexOf('"', m3u8Pos) + 1;
                    int end = detailJson.indexOf('"', m3u8Pos);
                    if (start > 0 && end > start) {
                        return detailJson.substring(start, end).replace("\\/", "/");
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }
    }

    // ===== 2. PROVEEDOR INTERNET ARCHIVE =====
    public static class ArchiveOrgProvider implements SearchProvider {
        private final String name;

        public ArchiveOrgProvider(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public List<StreamSource> search(String query) throws Exception {
            List<StreamSource> results = new ArrayList<>();
            String q = URLEncoder.encode(query.trim() + " AND mediatype:movies", "UTF-8");
            String apiUrl = "https://archive.org/advancedsearch.php?q=" + q
                    + "&fl[]=identifier&fl[]=title&rows=8&output=json";

            String json = httpGet(apiUrl, 5000, 7000);
            if (json == null || json.isEmpty()) return results;

            JSONObject root = new JSONObject(json);
            JSONObject response = root.optJSONObject("response");
            if (response == null) return results;

            JSONArray docs = response.optJSONArray("docs");
            if (docs == null) return results;

            for (int i = 0; i < docs.length(); i++) {
                JSONObject doc = docs.optJSONObject(i);
                if (doc == null) continue;
                String id = doc.optString("identifier", "").trim();
                String title = doc.optString("title", id).trim();
                if (id.isEmpty()) continue;

                String mp4Url = "https://archive.org/download/" + id + "/" + id + ".mp4";
                results.add(new StreamSource("[" + name + "] " + title, mp4Url));
            }
            return results;
        }
    }

    // ===== 3. PROVEEDOR LISTAS M3U (IPTV / TDT) =====
    public static class M3uProvider implements SearchProvider {
        private final String name;
        private final String m3uUrl;

        public M3uProvider(String name, String m3uUrl) {
            this.name = name;
            this.m3uUrl = m3uUrl;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public List<StreamSource> search(String query) throws Exception {
            List<StreamSource> results = new ArrayList<>();
            String content = httpGet(m3uUrl, 10000, 25000);
            if (content == null || content.isEmpty()) return results;

            String q = query.toLowerCase().trim();
            String[] lines = content.split("\n");
            String currentTitle = null;

            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty()) continue;

                if (line.startsWith("#EXTINF:")) {
                    int commaIdx = line.lastIndexOf(',');
                    currentTitle = (commaIdx >= 0 && commaIdx < line.length() - 1)
                            ? line.substring(commaIdx + 1).trim()
                            : "Canal";
                } else if (!line.startsWith("#") && currentTitle != null) {
                    if (currentTitle.toLowerCase().contains(q)) {
                        results.add(new StreamSource("[" + name + "] " + currentTitle, line));
                    }
                    currentTitle = null;
                }
            }
            return results;
        }
    }
}
