package com.example.hud;

import android.content.Context;
import android.os.StatFs;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** Gde se mape cuvaju na telefonu, i osnovne operacije nad njima. */
final class MapStore {

    private static final String MAGIC = "mapsforge binary OSM";

    private MapStore() {
    }

    /** Folder aplikacije na memoriji telefona; ne treba posebna dozvola na Androidu 4.4+. */
    static File dir(Context c) {
        File base = c.getExternalFilesDir("maps");
        if (base == null) {
            base = new File(c.getFilesDir(), "maps");
        }
        if (!base.exists()) {
            base.mkdirs();
        }
        return base;
    }

    static File file(Context c, MapCatalog.Country k) {
        return new File(dir(c), k.fileName());
    }

    /** Fajl u koji se upisuje dok preuzimanje traje (omogucava nastavak posle prekida). */
    static File partFile(Context c, MapCatalog.Country k) {
        return new File(dir(c), k.fileName() + ".part");
    }

    static boolean isInstalled(Context c, MapCatalog.Country k) {
        File f = file(c, k);
        return f.isFile() && f.length() > 0;
    }

    static long installedSize(Context c, MapCatalog.Country k) {
        return isInstalled(c, k) ? file(c, k).length() : 0L;
    }

    static long partialSize(Context c, MapCatalog.Country k) {
        File f = partFile(c, k);
        return f.isFile() ? f.length() : 0L;
    }

    static void delete(Context c, MapCatalog.Country k) {
        file(c, k).delete();
        partFile(c, k).delete();
    }

    static long totalInstalled(Context c) {
        long sum = 0;
        for (MapCatalog.Country k : MapCatalog.COUNTRIES) {
            sum += installedSize(c, k);
        }
        return sum;
    }

    @SuppressWarnings("deprecation")
    static long freeSpace(Context c) {
        StatFs s = new StatFs(dir(c).getPath());
        return (long) s.getAvailableBlocks() * (long) s.getBlockSize();
    }

    /** Provera da preuzeti fajl zaista pocinje kao Mapsforge mapa (a ne kao HTML stranica greske). */
    static boolean looksLikeMapsforge(File f) {
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] head = new byte[MAGIC.length()];
            int read = 0;
            while (read < head.length) {
                int n = in.read(head, read, head.length - read);
                if (n < 0) {
                    return false;
                }
                read += n;
            }
            return MAGIC.equals(new String(head, "US-ASCII"));
        } catch (IOException e) {
            return false;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    static String formatSize(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
