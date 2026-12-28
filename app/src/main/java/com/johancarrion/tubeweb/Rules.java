package com.johancarrion.tubeweb;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Reglas del bloqueador. Vienen dentro del APK y se actualizan una vez al día.
 * Solo se descargan datos (dominios y selectores), nunca código.
 */
final class Rules {
    private static final String RULES_URL =
            "https://raw.githubusercontent.com/JohanCarrion1/instalador-PWA/yt-pwa/app/src/main/assets/rules.json";
    private static final String HOSTS_URL =
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext";
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final int LIMIT = 2_000_000;
    /** Nunca se bloquean: sin ellos YouTube no carga. */
    private static final String[] NEEDED = {"youtube.com", "googlevideo.com", "ytimg.com", "ggpht.com",
            "google.com", "gstatic.com", "googleapis.com", "googleusercontent.com"};
    private static final String[] BUILT_IN = {
            "adnxs.com", "adsrvr.org", "amazon-adsystem.com", "casalemedia.com", "criteo.com", "criteo.net",
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
            "adsafeprotected.com", "outbrain.com", "pubmatic.com", "rubiconproject.com",
            "scorecardresearch.com", "taboola.com"};

    private final Context context;
    private volatile Set<String> hosts;

    Rules(Context context) {
        this.context = context.getApplicationContext();
        hosts = parseHosts(cached("hosts.txt"));
    }

    boolean blocks(String host) {
        if (host == null) return false;
        String domain = host.toLowerCase(Locale.ROOT);
        for (String needed : NEEDED) {
            if (domain.equals(needed) || domain.endsWith("." + needed)) return false;
        }
        while (domain.indexOf('.') > 0) {
            if (hosts.contains(domain)) return true;
            domain = domain.substring(domain.indexOf('.') + 1);
        }
        return false;
    }

    /** El script del APK precedido por las reglas vigentes. */
    String script() {
        String json = cached("rules.json");
        if (!valid(json)) json = asset("rules.json");
        return "window.__TUBE_RULES=" + json + ";\n" + asset("adblock.js") + "\n" + asset("playback.js");
    }

    void updateInBackground() {
        File stamp = new File(context.getFilesDir(), "hosts.txt");
        File rulesFile = new File(context.getFilesDir(), "rules.json");
        long now = System.currentTimeMillis();
        if (now - stamp.lastModified() < DAY && now - rulesFile.lastModified() < DAY) return;
        new Thread(() -> {
            try {
                String json = download(RULES_URL);
                if (valid(json)) save("rules.json", new JSONObject(json).toString());
            } catch (IOException | JSONException ignored) {
                // Sin conexión: se reintenta al abrir la app otra vez.
            }
            try {
                String list = download(HOSTS_URL);
                Set<String> parsed = parseHosts(list);
                if (parsed.size() > 500) { // descarta páginas de error o listas truncadas
                    save("hosts.txt", list);
                    hosts = parsed;
                }
            } catch (IOException ignored) {
            }
        }).start();
    }

    private static boolean valid(String json) {
        try {
            JSONObject o = new JSONObject(json);
            for (String name : new String[] {"keys", "hide", "adShowing", "skip"}) {
                JSONArray a = o.getJSONArray(name);
                for (int i = 0; i < a.length(); i++) {
                    String value = a.getString(i);
                    if (value.contains("{") || value.contains("}")) return false;
                }
            }
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    private static Set<String> parseHosts(String list) {
        Set<String> result = new HashSet<>(Arrays.asList(BUILT_IN));
        for (String line : list.split("\n")) {
            String domain = line.trim().toLowerCase(Locale.ROOT);
            if (domain.matches("[a-z0-9_-]+(\\.[a-z0-9_-]+)+")) result.add(domain);
        }
        return result;
    }

    private String cached(String name) {
        try (InputStream in = new FileInputStream(new File(context.getFilesDir(), name))) {
            return read(in);
        } catch (IOException e) {
            return "";
        }
    }

    String asset(String name) {
        try (InputStream in = context.getAssets().open(name)) {
            return read(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void save(String name, String text) throws IOException {
        File temp = new File(context.getFilesDir(), name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!temp.renameTo(new File(context.getFilesDir(), name))) throw new IOException("No se pudo guardar");
    }

    private static String download(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        try (InputStream in = c.getInputStream()) {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            return read(in);
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) != -1; ) {
            if (bytes.size() + n > LIMIT) throw new IOException("Archivo demasiado grande");
            bytes.write(buffer, 0, n);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
}
