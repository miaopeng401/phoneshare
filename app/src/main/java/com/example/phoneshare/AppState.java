package com.example.phoneshare;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class AppState {
    private static final AppState INSTANCE = new AppState();
    private static final String PREF = "phoneshare";
    private static final int MAX_RECORDS = 60;

    private SharedPreferences prefs;
    private final List<SharedDir> dirs = new ArrayList<>();
    private final List<TransferRecord> records = new ArrayList<>();
    private String pin = "";
    private String token = "";
    private String serverIp = "";
    private int serverPort = 0;
    private boolean running = false;

    public static AppState get() {
        return INSTANCE;
    }

    public synchronized void init(Context context) {
        if (prefs != null) return;
        prefs = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        pin = prefs.getString("pin", "");
        if (pin == null || pin.isEmpty()) {
            pin = randomDigits(6);
            prefs.edit().putString("pin", pin).apply();
        }
        token = prefs.getString("token", "");
        if (token == null || token.isEmpty()) {
            token = UUID.randomUUID().toString().replace("-", "");
            prefs.edit().putString("token", token).apply();
        }
        loadDirs();
    }

    public synchronized String getPin() {
        return pin;
    }

    public synchronized String getToken() {
        return token;
    }

    public synchronized void resetPin() {
        pin = randomDigits(6);
        token = UUID.randomUUID().toString().replace("-", "");
        prefs.edit().putString("pin", pin).putString("token", token).apply();
    }

    public synchronized String getServerIp() {
        return serverIp;
    }

    public synchronized void setServerIp(String ip) {
        serverIp = ip == null ? "" : ip;
    }

    public synchronized int getServerPort() {
        return serverPort;
    }

    public synchronized void setServerPort(int port) {
        serverPort = port;
    }

    public synchronized boolean isRunning() {
        return running;
    }

    public synchronized void setRunning(boolean value) {
        running = value;
    }

    public synchronized List<SharedDir> getDirs() {
        return Collections.unmodifiableList(new ArrayList<>(dirs));
    }

    public synchronized SharedDir findDir(String id) {
        if (id == null) return null;
        for (SharedDir d : dirs) {
            if (d.id.equals(id)) return d;
        }
        return null;
    }

    public synchronized void addDir(String name, String treeUri, boolean readOnly) {
        String id = "d" + UUID.randomUUID().toString().substring(0, 6);
        dirs.add(new SharedDir(id, name, treeUri, readOnly));
        saveDirs();
    }

    public synchronized void removeDir(String id) {
        for (int i = dirs.size() - 1; i >= 0; i--) {
            if (dirs.get(i).id.equals(id)) {
                dirs.remove(i);
                saveDirs();
                return;
            }
        }
    }

    public synchronized void setReadOnly(String id, boolean readOnly) {
        for (int i = 0; i < dirs.size(); i++) {
            SharedDir old = dirs.get(i);
            if (old.id.equals(id)) {
                dirs.set(i, new SharedDir(old.id, old.name, old.treeUri, readOnly));
                saveDirs();
                return;
            }
        }
    }

    public synchronized void addRecord(String action, String detail) {
        records.add(0, new TransferRecord(action, detail));
        while (records.size() > MAX_RECORDS) {
            records.remove(records.size() - 1);
        }
    }

    public synchronized List<TransferRecord> getRecords() {
        return Collections.unmodifiableList(new ArrayList<>(records));
    }

    private void loadDirs() {
        dirs.clear();
        String raw = prefs.getString("dirs", "");
        if (raw == null || raw.isEmpty()) return;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length != 4) continue;
            try {
                dirs.add(new SharedDir(dec(parts[0]), dec(parts[1]), dec(parts[2]), "1".equals(parts[3])));
            } catch (Exception ignored) {
            }
        }
    }

    private void saveDirs() {
        StringBuilder sb = new StringBuilder();
        for (SharedDir d : dirs) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(enc(d.id)).append('\t')
                    .append(enc(d.name)).append('\t')
                    .append(enc(d.treeUri)).append('\t')
                    .append(d.readOnly ? "1" : "0");
        }
        prefs.edit().putString("dirs", sb.toString()).apply();
    }

    private static String enc(String value) {
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String dec(String value) {
        return new String(Base64.decode(value, Base64.NO_WRAP), StandardCharsets.UTF_8);
    }

    private static String randomDigits(int length) {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) sb.append(random.nextInt(10));
        return sb.toString();
    }
}
