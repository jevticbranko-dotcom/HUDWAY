package com.example.hud;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Preuzima mape u pozadinskoj niti. Jedan primerak za celu aplikaciju, pa preuzimanje
 * ne staje kada se ekran sa mapama zatvori. Podrzava nastavak posle prekida (.part fajl).
 */
final class MapDownloader {

    interface Listener {
        void onDownloadsChanged();
    }

    static final class State {
        volatile boolean running;
        volatile boolean cancelled;
        volatile long done;
        volatile long total;      // 0 = nepoznato
        volatile String error;    // null = nema greske
    }

    /** Greska pre nego sto je ijedan bajt stigao: ima smisla probati sledeci server. */
    private static final class SetupException extends IOException {
        SetupException(String message) {
            super(message);
        }
    }

    private static final MapDownloader INSTANCE = new MapDownloader();

    static MapDownloader get() {
        return INSTANCE;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, State> states = new HashMap<String, State>();
    private final List<Listener> listeners = new ArrayList<Listener>();
    private volatile long lastNotify = 0L;

    private MapDownloader() {
    }

    synchronized State state(MapCatalog.Country k) {
        State s = states.get(k.path);
        if (s == null) {
            s = new State();
            states.put(k.path, s);
        }
        return s;
    }

    void addListener(Listener l) {
        synchronized (listeners) {
            if (!listeners.contains(l)) {
                listeners.add(l);
            }
        }
    }

    void removeListener(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    private void notifyChanged(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastNotify < 250L) {
            return;
        }
        lastNotify = now;
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Listener> copy;
                synchronized (listeners) {
                    copy = new ArrayList<Listener>(listeners);
                }
                for (Listener l : copy) {
                    l.onDownloadsChanged();
                }
            }
        });
    }

    void start(Context ctx, final MapCatalog.Country k) {
        final Context app = ctx.getApplicationContext();
        final State st = state(k);
        synchronized (st) {
            if (st.running) {
                return;
            }
            st.running = true;
            st.cancelled = false;
            st.error = null;
            st.done = 0L;
            st.total = 0L;
        }
        notifyChanged(true);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runDownload(app, k, st);
                } finally {
                    st.running = false;
                    notifyChanged(true);
                }
            }
        }, "map-download").start();
    }

    /** Prekida preuzimanje i brise nedovrseni fajl. */
    void cancel(MapCatalog.Country k) {
        state(k).cancelled = true;
    }

    private void runDownload(Context app, MapCatalog.Country k, State st) {
        File part = MapStore.partFile(app, k);
        File dest = MapStore.file(app, k);
        StringBuilder errors = new StringBuilder();
        boolean success = false;

        for (String base : MapCatalog.BASES) {
            if (st.cancelled) {
                break;
            }
            String url = base + k.path;
            try {
                download(app, url, part, st);
                if (st.cancelled) {
                    break;
                }
                if (!MapStore.looksLikeMapsforge(part)) {
                    part.delete();
                    throw new IOException("Preuzeti fajl nije ispravna mapa");
                }
                dest.delete();
                if (!part.renameTo(dest)) {
                    throw new IOException("Ne mogu da sačuvam fajl");
                }
                success = true;
                break;
            } catch (SetupException e) {
                errors.append(url).append(" \u2192 ").append(e.getMessage()).append('\n');
            } catch (IOException e) {
                // greska usred preuzimanja: .part ostaje, pa "Nastavi" ide dalje od tog mesta
                errors.append(msg(e)).append('\n');
                break;
            }
        }

        if (st.cancelled) {
            part.delete();
            st.error = null;
        } else if (success) {
            st.error = null;
        } else {
            String text = errors.toString().trim();
            st.error = text.length() > 0 ? text : "Nema dostupnog servera";
        }
    }

    private void download(Context app, String urlStr, File part, State st) throws IOException {
        long existing = part.isFile() ? part.length() : 0L;

        HttpURLConnection conn;
        int code;
        try {
            conn = open(urlStr, existing);
            code = conn.getResponseCode();
            if (code == 416 && existing > 0) {
                // nastavak nije moguc (fajl je promenjen ili je vec kompletan): pocni iznova
                conn.disconnect();
                part.delete();
                existing = 0L;
                conn = open(urlStr, 0L);
                code = conn.getResponseCode();
            }
        } catch (IOException e) {
            throw new SetupException(msg(e));
        }

        try {
            if (code != 200 && code != 206) {
                throw new SetupException("HTTP " + code);
            }
            boolean resumed = (code == 206 && existing > 0);
            if (!resumed) {
                existing = 0L;
            }

            long contentLen = parseLong(conn.getHeaderField("Content-Length"));
            long total = contentLen > 0 ? existing + contentLen : 0L;

            if (total > 0) {
                long need = total - existing;
                if (MapStore.freeSpace(app) < need + 20L * 1024L * 1024L) {
                    throw new IOException("Nema dovoljno slobodnog prostora (potrebno oko "
                            + MapStore.formatSize(need) + ")");
                }
            }

            st.total = total;
            st.done = existing;
            notifyChanged(true);

            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(part, resumed);
            try {
                byte[] buf = new byte[32 * 1024];
                int n;
                while (!st.cancelled && (n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    st.done += n;
                    notifyChanged(false);
                }
            } finally {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }

            if (st.cancelled) {
                return;
            }
            if (total > 0 && part.length() != total) {
                throw new IOException("Preuzimanje je prekinuto; \"Nastavi\" ide dalje od tog mesta");
            }
        } finally {
            conn.disconnect();
        }
    }

    /** Otvara vezu i sam prati preusmeravanja (HttpURLConnection to ne radi izmedju http i https). */
    private HttpURLConnection open(String urlStr, long rangeStart) throws IOException {
        String current = urlStr;
        for (int i = 0; i < 5; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "HUD-Copilot/0.1 (Android)");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (rangeStart > 0) {
                c.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            }
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = c.getHeaderField("Location");
                c.disconnect();
                if (location == null) {
                    throw new IOException("Preusmeravanje bez adrese");
                }
                current = new URL(new URL(current), location).toString();
                continue;
            }
            return c;
        }
        throw new IOException("Previše preusmeravanja");
    }

    private static long parseLong(String s) {
        if (s == null) {
            return -1L;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static String msg(IOException e) {
        String m = e.getMessage();
        return m != null ? m : e.getClass().getSimpleName();
    }
}
