package com.voiceguard.android;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Журнал сессий записи: время начала/конца, приглушались ли
 * уведомления и какое приложение было на экране.
 * Хранится в простом текстовом файле (последние 100 записей).
 */
public final class HistoryStore {
    private static final String TAG = "VoiceGuard";
    private static final String FILE_NAME = "history.txt";
    private static final int MAX_ENTRIES = 100;
    private static final long MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000;

    private HistoryStore() {
    }

    public static synchronized void append(
            Context context,
            long startMs,
            long endMs,
            boolean shielded,
            String pkg) {

        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            List<String> lines = readLines(file);

            // Записи старше 30 дней удаляем.
            long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
            List<String> fresh = new ArrayList<>();
            for (String line : lines) {
                try {
                    int sep = line.indexOf('|');
                    long start = Long.parseLong(line.substring(0, sep));
                    if (start >= cutoff) {
                        fresh.add(line);
                    }
                } catch (Exception e) {
                    // Битая строка — просто отбрасываем.
                }
            }
            lines = fresh;

            lines.add(startMs + "|" + endMs + "|"
                    + (shielded ? "1" : "0") + "|"
                    + (pkg == null ? "" : pkg));

            while (lines.size() > MAX_ENTRIES) {
                lines.remove(0);
            }

            try (OutputStreamWriter writer = new OutputStreamWriter(
                    new FileOutputStream(file, false),
                    StandardCharsets.UTF_8)) {
                for (String line : lines) {
                    writer.write(line);
                    writer.write("\n");
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "History append failed", e);
        }
    }

    public static synchronized List<Entry> read(Context context) {
        List<Entry> result = new ArrayList<>();
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            for (String line : readLines(file)) {
                String[] parts = line.split("\\|", -1);
                if (parts.length < 4) {
                    continue;
                }
                result.add(new Entry(
                        Long.parseLong(parts[0]),
                        Long.parseLong(parts[1]),
                        "1".equals(parts[2]),
                        parts[3]
                ));
            }
        } catch (Exception e) {
            Log.w(TAG, "History read failed", e);
        }
        return result;
    }

    public static synchronized void clear(Context context) {
        try {
            new File(context.getFilesDir(), FILE_NAME).delete();
        } catch (Exception e) {
            Log.w(TAG, "History clear failed", e);
        }
    }

    private static List<String> readLines(File file) {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) {
            return lines;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        new FileInputStream(file),
                        StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    lines.add(line);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "History file read failed", e);
        }
        return lines;
    }

    public static final class Entry {
        public final long startMs;
        public final long endMs;
        public final boolean shielded;
        public final String pkg;

        public Entry(long startMs, long endMs, boolean shielded, String pkg) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.shielded = shielded;
            this.pkg = pkg;
        }
    }
}
