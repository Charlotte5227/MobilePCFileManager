package com.mobilepcfilemanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(25, 35, 54);
    private static final int PURPLE = Color.rgb(79, 70, 229);
    private static final int PALE = Color.rgb(243, 245, 250);
    private static final Set<String> PC_ONLY = new HashSet<>();

    static {
        String[] extensions = {".exe", ".msi", ".msp", ".appx", ".msix", ".bat", ".cmd", ".com", ".scr", ".ps1", ".psm1", ".psd1", ".ps1xml", ".vbs", ".vbe", ".hta", ".reg", ".lnk", ".url", ".jar", ".sh", ".dll", ".sys", ".iso", ".rom", ".nes", ".gba", ".gbc", ".nds", ".xci", ".nsp", ".pak", ".unity3d"};
        for (String extension : extensions) PC_ONLY.add(extension);
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private LinearLayout rows;
    private TextView status;
    private TextView location;
    private String currentPath;
    private JSONObject settings;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        settings = getPreferences(MODE_PRIVATE).getString("config", "").isEmpty()
                ? new JSONObject() : parseObject(getPreferences(MODE_PRIVATE).getString("config", "{}"));
        renderShell();
        if (getString("localUrl").isEmpty() && getString("tailUrl").isEmpty()) showSettings();
        else load(null);
    }

    private void renderShell() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(18), dp(16), dp(24));
        page.setBackgroundColor(PALE);
        scroll.addView(page);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("PCファイル", 23, INK, true);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button settingsButton = button("設定", false);
        settingsButton.setOnClickListener(v -> showSettings());
        titleRow.addView(settingsButton);
        page.addView(titleRow);

        status = text("接続先を設定してください", 13, Color.DKGRAY, false);
        LinearLayout.LayoutParams statusParams = params(-1, -2); statusParams.topMargin = dp(10); statusParams.bottomMargin = dp(8);
        page.addView(status, statusParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.addView(actionButton("更新", () -> load(currentPath)));
        actions.addView(actionButton("⬆ 一つ上へ", this::goUp));
        actions.addView(actionButton("＋ フォルダー作成", this::createFolder));
        actions.addView(actionButton("家のWi-Fiで起動信号を送る", () -> confirmWake(false)));
        actions.addView(actionButton("外出先から起動信号を送る", () -> confirmWake(true)));
        actions.addView(actionButton("PCをシャットダウン", this::confirmShutdown));
        page.addView(actions);

        location = text("このPC", 14, INK, true);
        LinearLayout.LayoutParams locationParams = params(-1, -2); locationParams.topMargin = dp(12); locationParams.bottomMargin = dp(8);
        page.addView(location, locationParams);
        rows = new LinearLayout(this); rows.setOrientation(LinearLayout.VERTICAL); page.addView(rows);
        setContentView(scroll);
    }

    private void load(String path) {
        requestJson("/api/list" + (path == null ? "" : "?path=" + enc(path)), "GET", null, result -> {
            currentPath = result.isNull("path") ? null : result.optString("path", null);
            location.setText(currentPath == null ? "このPC" : currentPath);
            rows.removeAllViews();
            JSONArray items = result.optJSONArray("items");
            if (items == null || items.length() == 0) { rows.addView(card(text("この場所に項目はありません", 14, Color.GRAY, false))); return; }
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) addItem(item);
            }
        });
    }

    private void goUp() {
        if (currentPath == null || currentPath.length() <= 3) { load(null); return; }
        String trimmed = currentPath.replaceAll("[\\\\/]+$", "");
        int separator = trimmed.lastIndexOf('\\');
        String parent = separator <= 2 ? trimmed.substring(0, 2) + "\\" : trimmed.substring(0, separator);
        load(parent);
    }

    private void addItem(JSONObject item) {
        String name = item.optString("name");
        String path = item.optString("path");
        String kind = item.optString("kind");
        boolean folder = kind.equals("Folder") || kind.equals("Fixed") || kind.equals("Removable") || kind.equals("Network");
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(11), dp(8), dp(11));
        card.setBackgroundColor(Color.WHITE);
        LinearLayout.LayoutParams cp = params(-1, -2); cp.bottomMargin = dp(7); card.setLayoutParams(cp);
        TextView icon = text(folder ? "📁" : "📄", 20, PURPLE, false); card.addView(icon, fixed(dp(32), dp(34)));
        LinearLayout labels = new LinearLayout(this); labels.setOrientation(LinearLayout.VERTICAL);
        TextView nameView = text(name, 14, INK, true);
        TextView meta = text(folder ? (item.optString("detail", "フォルダー")) : formatBytes(item.optLong("length", -1)), 11, Color.GRAY, false);
        labels.addView(nameView); labels.addView(meta);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.leftMargin = dp(8); card.addView(labels, lp);
        Button more = button("⋮", false); more.setMinWidth(dp(44)); more.setOnClickListener(v -> showItemActions(item, folder)); card.addView(more);
        card.setOnClickListener(v -> { if (folder) load(path); else openOnPhone(item); });
        rows.addView(card);
    }

    private void showItemActions(JSONObject item, boolean folder) {
        String name = item.optString("name");
        String[] choices = folder
                ? new String[]{"開く", "PCで開く", "名前を変更", "移動"}
                : new String[]{"スマホで開く", "PCで開く", "名前を変更", "移動"};
        new AlertDialog.Builder(this).setTitle(name).setItems(choices, (dialog, which) -> {
            if (which == 0) { if (folder) load(item.optString("path")); else openOnPhone(item); }
            else if (which == 1) openOnPc(item.optString("path"), name);
            else if (which == 2) rename(item);
            else move(item);
        }).show();
    }

    private void openOnPhone(JSONObject item) {
        String name = item.optString("name");
        if (isPcOnly(name)) {
            new AlertDialog.Builder(this).setTitle("PCでのみ開けます")
                    .setMessage(name + " はスマホでは開かない形式です。PCで開きますか？")
                    .setNegativeButton("キャンセル", null).setPositiveButton("PCで開く", (d, w) -> openOnPc(item.optString("path"), name)).show();
            return;
        }
        setStatus("ファイルを取得中…");
        io.execute(() -> {
            try {
                File file = downloadToCache(item.optString("path"), name);
                main.post(() -> launchFile(file, name));
            } catch (Exception e) { main.post(() -> toastError(e)); }
        });
    }

    private void launchFile(File file, String name) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", file);
            String mime = mimeFor(name);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "ファイルを開く"));
        } catch (Exception e) {
            new AlertDialog.Builder(this).setMessage("このファイルを開くアプリが見つからないか、Androidの許可が必要です。\n" + e.getMessage())
                    .setPositiveButton("OK", null).show();
        }
    }

    private File downloadToCache(String path, String name) throws Exception {
        Exception last = null;
        for (String base : bases()) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(base + "/api/file?path=" + enc(path));
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(3500); connection.setReadTimeout(30000);
                connection.setRequestProperty("Authorization", "Bearer " + getString("token"));
                connection.connect();
                if (connection.getResponseCode() == 401) throw new IllegalStateException("アクセストークンを確認してください");
                if (connection.getResponseCode() == 403) throw new IllegalStateException("この形式はスマホから取得できません");
                if (connection.getResponseCode() >= 400) throw new IllegalStateException("ファイルを取得できません (HTTP " + connection.getResponseCode() + ")");
                File dir = new File(getCacheDir(), "open"); dir.mkdirs();
                File file = new File(dir, safeCacheName(name));
                try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                    byte[] buffer = new byte[64 * 1024]; int count;
                    while ((count = in.read(buffer)) >= 0) out.write(buffer, 0, count);
                }
                return file;
            } catch (Exception e) { last = e; if (e instanceof IllegalStateException) break; }
            finally { if (connection != null) connection.disconnect(); }
        }
        throw last == null ? new IllegalStateException("PCに接続できません") : last;
    }

    private void openOnPc(String path, String name) {
        new AlertDialog.Builder(this).setTitle("PCで開く")
                .setMessage("Windowsで開きますか？\n" + name + (name.toLowerCase(Locale.ROOT).endsWith(".exe") ? "\nこの実行ファイルはPC上で起動します。" : ""))
                .setNegativeButton("キャンセル", null).setPositiveButton("開く", (d, w) -> {
                    try { JSONObject body = new JSONObject().put("path", path); requestJson("/api/open-on-pc", "POST", body, result -> toast("PCで開きました")); }
                    catch (Exception e) { toastError(e); }
                }).show();
    }

    private void createFolder() {
        if (currentPath == null) { toast("先にドライブを開いてください"); return; }
        EditText input = edit("フォルダー名");
        new AlertDialog.Builder(this).setTitle("新しいフォルダー").setView(input)
                .setNegativeButton("キャンセル", null).setPositiveButton("作成", (d, w) -> {
                    try { requestJson("/api/mkdir", "POST", new JSONObject().put("parent", currentPath).put("name", input.getText().toString()), r -> load(currentPath)); }
                    catch (Exception e) { toastError(e); }
                }).show();
    }

    private void rename(JSONObject item) {
        EditText input = edit(item.optString("name"));
        new AlertDialog.Builder(this).setTitle("名前を変更").setView(input)
                .setNegativeButton("キャンセル", null).setPositiveButton("変更", (d, w) -> {
                    try { requestJson("/api/rename", "POST", new JSONObject().put("path", item.optString("path")).put("newName", input.getText().toString()), r -> load(currentPath)); }
                    catch (Exception e) { toastError(e); }
                }).show();
    }

    private void move(JSONObject item) {
        EditText input = edit("移動先のフォルダーパス");
        new AlertDialog.Builder(this).setTitle("移動先").setMessage("例: C:\\Users\\Name\\Documents").setView(input)
                .setNegativeButton("キャンセル", null).setPositiveButton("移動", (d, w) -> {
                    try { requestJson("/api/move", "POST", new JSONObject().put("path", item.optString("path")).put("destinationFolder", input.getText().toString()), r -> load(currentPath)); }
                    catch (Exception e) { toastError(e); }
                }).show();
    }

    private void showSettings() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(18), dp(8), dp(18), dp(4));
        EditText local = formField(form, "家のWi-Fi PCアドレス", getString("localUrl"), "http://192.168.1.20:5187");
        EditText tail = formField(form, "外出先のTailscale PCアドレス", getString("tailUrl"), "http://100.x.x.x:5187");
        EditText token = formField(form, "アクセストークン", getString("token"), "Windows Agentに表示"); token.setInputType(129);
        EditText broadcast = formField(form, "家のWoLブロードキャスト", getString("broadcast", "192.168.1.255"), "192.168.1.255");
        EditText mac = formField(form, "PCの有線LAN MACアドレス", getString("mac"), "AA:BB:CC:DD:EE:FF");
        EditText wanHost = formField(form, "外出先WoLのDDNS / 外部IPv4", getString("wanHost"), "example.ddns.net");
        EditText wanPort = formField(form, "外部WoL UDPポート", getString("wanPort", "3000"), "3000");
        ScrollView scroller = new ScrollView(this); scroller.addView(form);
        new AlertDialog.Builder(this).setTitle("接続・起動設定").setView(scroller)
                .setNegativeButton("閉じる", null).setPositiveButton("保存", (d, w) -> {
                    putString("localUrl", local.getText().toString()); putString("tailUrl", tail.getText().toString());
                    putString("token", token.getText().toString()); putString("broadcast", broadcast.getText().toString());
                    putString("mac", mac.getText().toString()); putString("wanHost", wanHost.getText().toString()); putString("wanPort", wanPort.getText().toString());
                    load(null);
                }).show();
    }

    private void confirmShutdown() {
        new AlertDialog.Builder(this).setTitle("PCをシャットダウン")
                .setMessage("未保存の作業を保存しましたか？ Windowsをシャットダウンします。")
                .setNegativeButton("キャンセル", null).setPositiveButton("シャットダウン", (d, w) -> {
                    requestJson("/api/power/shutdown", "POST", new JSONObject(), r -> toast("3秒後にシャットダウンします"));
                }).show();
    }

    private void confirmWake(boolean remote) {
        String host = remote ? getString("wanHost") : getString("broadcast", "192.168.1.255");
        String mac = getString("mac");
        int port = remote ? parsePort(getString("wanPort", "3000"), 3000) : 9;
        if (host.isEmpty() || mac.isEmpty()) { toast("設定でWoLの宛先とMACアドレスを登録してください"); showSettings(); return; }
        String title = remote ? "外出先からPCを起動" : "家のWi-FiからPCを起動";
        new AlertDialog.Builder(this).setTitle(title)
                .setMessage("起動信号を送ります。WoL対応の有線LAN接続と、ルーター側の転送設定が必要です。")
                .setNegativeButton("キャンセル", null).setPositiveButton("送信", (d, w) -> io.execute(() -> {
                    try { sendMagicPacket(host, port, mac); main.post(() -> toast("WoL信号を送信しました。起動完了はPCで確認してください")); }
                    catch (Exception e) { main.post(() -> toastError(e)); }
                })).show();
    }

    private void sendMagicPacket(String host, int port, String macText) throws Exception {
        String compact = macText.replace(":", "").replace("-", "").replace(".", "").trim();
        if (!compact.matches("(?i)[0-9a-f]{12}")) throw new IllegalArgumentException("MACアドレスはAA:BB:CC:DD:EE:FF形式で入力してください");
        byte[] mac = new byte[6];
        for (int i = 0; i < 6; i++) mac[i] = (byte) Integer.parseInt(compact.substring(i * 2, i * 2 + 2), 16);
        byte[] packet = new byte[102];
        for (int i = 0; i < 6; i++) packet[i] = (byte) 0xff;
        for (int i = 0; i < 16; i++) System.arraycopy(mac, 0, packet, 6 + i * 6, 6);
        InetAddress address = null;
        for (InetAddress candidate : InetAddress.getAllByName(host)) if (candidate.getAddress().length == 4) { address = candidate; break; }
        if (address == null) throw new IllegalArgumentException("IPv4の送信先が見つかりません");
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            for (int i = 0; i < 3; i++) {
                socket.send(new DatagramPacket(packet, packet.length, address, port));
                Thread.sleep(50);
            }
        }
    }

    private void requestJson(String path, String method, JSONObject body, Consumer<JSONObject> onSuccess) {
        io.execute(() -> {
            Exception last = null;
            for (String base : bases()) {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(base + path).openConnection();
                    connection.setConnectTimeout(3500); connection.setReadTimeout(12000); connection.setRequestMethod(method);
                    connection.setRequestProperty("Authorization", "Bearer " + getString("token"));
                    connection.setRequestProperty("Accept", "application/json");
                    if (body != null) {
                        connection.setDoOutput(true); connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                        try (OutputStream out = connection.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                    }
                    int code = connection.getResponseCode();
                    InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
                    String result = stream == null ? "{}" : new String(readAll(stream), StandardCharsets.UTF_8);
                    if (code == 401) throw new IllegalStateException("アクセストークンを確認してください");
                    if (code >= 400) {
                        JSONObject error = parseObject(result);
                        throw new IllegalStateException(error.optString("detail", error.optString("error", "通信エラー (HTTP " + code + ")")));
                    }
                    JSONObject json = parseObject(result);
                    main.post(() -> { setStatus(base.equals(normalize(getString("localUrl"))) ? "Wi-Fiで接続中" : "Tailscaleで接続中"); onSuccess.accept(json); });
                    return;
                } catch (Exception e) { last = e; if (e instanceof IllegalStateException) break; }
                finally { if (connection != null) connection.disconnect(); }
            }
            Exception failure = last == null ? new IllegalStateException("PCに接続できません。Wi-Fi / Tailscaleとアドレスを確認してください") : last;
            main.post(() -> { setStatus("PCに接続できません"); toastError(failure); });
        });
    }

    private List<String> bases() {
        List<String> result = new ArrayList<>();
        String local = normalize(getString("localUrl")); String tail = normalize(getString("tailUrl"));
        if (!local.isEmpty()) result.add(local);
        if (!tail.isEmpty() && !tail.equals(local)) result.add(tail);
        return result;
    }

    private EditText formField(LinearLayout form, String label, String value, String hint) {
        TextView caption = text(label, 12, Color.DKGRAY, true); LinearLayout.LayoutParams lp = params(-1, -2); lp.topMargin = dp(8); form.addView(caption, lp);
        EditText field = edit(hint); field.setText(value); form.addView(field, params(-1, -2)); return field;
    }

    private void putString(String key, String value) { settings = (settings == null ? new JSONObject() : settings); try { settings.put(key, value.trim()); } catch (Exception ignored) {} getPreferences(MODE_PRIVATE).edit().putString("config", settings.toString()).apply(); }
    private String getString(String key) { return settings == null ? "" : settings.optString(key, ""); }
    private String getString(String key, String fallback) { return settings == null ? fallback : settings.optString(key, fallback); }

    private void setStatus(String value) { if (status != null) status.setText(value); }
    private void toast(String value) { android.widget.Toast.makeText(this, value, android.widget.Toast.LENGTH_LONG).show(); }
    private void toastError(Exception e) { toast(e.getMessage() == null ? "エラーが発生しました" : e.getMessage()); }
    private Button actionButton(String label, Runnable action) { Button b = button(label, true); b.setOnClickListener(v -> action.run()); return b; }
    private Button button(String label, boolean primary) { Button b = new Button(this); b.setText(label); b.setAllCaps(false); if (primary) { b.setTextColor(Color.WHITE); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PURPLE)); } return b; }
    private TextView text(String value, int sp, int color, boolean bold) { TextView t = new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color); if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD); return t; }
    private EditText edit(String hint) { EditText e = new EditText(this); e.setSingleLine(true); e.setTextSize(14); e.setHint(hint); return e; }
    private LinearLayout card(View child) { LinearLayout box = new LinearLayout(this); box.setPadding(dp(14), dp(14), dp(14), dp(14)); box.setBackgroundColor(Color.WHITE); box.addView(child); return box; }
    private LinearLayout.LayoutParams params(int width, int height) { return new LinearLayout.LayoutParams(width, height); }
    private LinearLayout.LayoutParams fixed(int width, int height) { return new LinearLayout.LayoutParams(width, height); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private String normalize(String value) { String s = value == null ? "" : value.trim(); if (s.isEmpty()) return ""; if (!s.contains("://")) s = "http://" + s; return s.replaceAll("/$", ""); }
    private String enc(String value) { try { return URLEncoder.encode(value, "UTF-8"); } catch (Exception e) { return value; } }
    private int parsePort(String value, int fallback) { try { int p = Integer.parseInt(value); return p >= 1 && p <= 65535 ? p : fallback; } catch (Exception e) { return fallback; } }
    private boolean isPcOnly(String name) { int dot = name.lastIndexOf('.'); return dot >= 0 && PC_ONLY.contains(name.substring(dot).toLowerCase(Locale.ROOT)); }
    private String safeCacheName(String name) { String clean = name.replaceAll("[^A-Za-z0-9._-]", "_"); if (clean.isEmpty()) clean = "file.bin"; return clean; }
    private String mimeFor(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".md")) return "text/markdown";
        if (lower.endsWith(".csv")) return "text/csv";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        String guessed = java.net.URLConnection.guessContentTypeFromName(name); return guessed == null ? "application/octet-stream" : guessed;
    }
    private String formatBytes(long value) { if (value < 0) return "ファイル"; if (value < 1024) return value + " B"; if (value < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", value / 1024.0); if (value < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", value / (1024.0 * 1024)); return String.format(Locale.ROOT, "%.1f GB", value / (1024.0 * 1024 * 1024)); }
    private JSONObject parseObject(String value) { try { return new JSONObject(value); } catch (Exception e) { return new JSONObject(); } }
    private byte[] readAll(InputStream stream) throws Exception { ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count; while ((count = stream.read(buffer)) >= 0) out.write(buffer, 0, count); return out.toByteArray(); }

    @Override protected void onDestroy() { super.onDestroy(); io.shutdownNow(); }
}
