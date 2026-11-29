package com.example.phoneshare;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;

import java.util.List;

public class MainActivity extends AppCompatActivity {
    private TextView tvStatus;
    private TextView tvAddress;
    private TextView tvPin;
    private TextView tvLog;
    private ImageView ivQr;
    private Button btnToggle;
    private LinearLayout llDirs;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String lastQrUrl = "";
    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    private final ActivityResultLauncher<Uri> pickDir = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                try {
                    getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    DocumentFile file = DocumentFile.fromTreeUri(this, uri);
                    String name = file != null && file.getName() != null ? file.getName() : "共享目录";
                    AppState.get().addDir(name, uri.toString(), false);
                    Toast.makeText(this, "已添加：" + name, Toast.LENGTH_SHORT).show();
                    refresh();
                } catch (Exception e) {
                    Toast.makeText(this, "授权失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> requestNotification = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppState.get().init(this);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tvServiceStatus);
        tvAddress = findViewById(R.id.tvAddress);
        tvPin = findViewById(R.id.tvPin);
        tvLog = findViewById(R.id.tvTransferLog);
        ivQr = findViewById(R.id.ivQr);
        btnToggle = findViewById(R.id.btnToggle);
        llDirs = findViewById(R.id.llSharedDirs);

        btnToggle.setOnClickListener(v -> toggleService());
        findViewById(R.id.btnCopyAddress).setOnClickListener(v -> copyAddress());
        findViewById(R.id.btnResetPin).setOnClickListener(v -> {
            AppState.get().resetPin();
            Toast.makeText(this, "密码已重置，电脑端需重新登录", Toast.LENGTH_SHORT).show();
            refresh();
        });
        findViewById(R.id.btnAddDir).setOnClickListener(v -> pickDir.launch(null));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refreshRunnable);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refreshRunnable);
    }

    private void toggleService() {
        Intent intent = new Intent(this, FileServerService.class);
        if (AppState.get().isRunning()) {
            stopService(intent);
            Toast.makeText(this, "服务已停止", Toast.LENGTH_SHORT).show();
        } else {
            if (AppState.get().getDirs().isEmpty()) {
                Toast.makeText(this, "请先添加一个共享目录", Toast.LENGTH_SHORT).show();
                return;
            }
            ContextCompat.startForegroundService(this, intent);
            Toast.makeText(this, "服务正在启动", Toast.LENGTH_SHORT).show();
        }
        refresh();
    }

    private void copyAddress() {
        String url = buildUrl();
        if (url == null) {
            Toast.makeText(this, "请先启动服务", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("访问地址", url));
            Toast.makeText(this, "地址已复制", Toast.LENGTH_SHORT).show();
        }
    }

    private String buildUrl() {
        if (!AppState.get().isRunning()) return null;
        String ip = AppState.get().getServerIp();
        int port = AppState.get().getServerPort();
        if (ip == null || ip.isEmpty() || ip.equals("0.0.0.0") || port <= 0) return null;
        return "http://" + ip + ":" + port + "/?token=" + AppState.get().getToken();
    }

    private void refresh() {
        boolean running = AppState.get().isRunning();
        String url = buildUrl();
        tvStatus.setText(running ? "服务运行中" : "服务未启动");
        btnToggle.setText(running ? "停止服务" : "启动服务");
        tvAddress.setText(url == null ? "连接同一 WiFi 后启动服务" : url);
        tvPin.setText("访问密码：" + AppState.get().getPin());

        if (url != null && !url.equals(lastQrUrl)) {
            lastQrUrl = url;
            Bitmap bitmap = QrCodeUtil.encode(url, 400);
            ivQr.setImageBitmap(bitmap);
        } else if (url == null && !lastQrUrl.isEmpty()) {
            lastQrUrl = "";
            ivQr.setImageBitmap(null);
        }

        renderDirs();
        List<TransferRecord> records = AppState.get().getRecords();
        if (records.isEmpty()) {
            tvLog.setText("暂无传输记录");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(8, records.size()); i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(records.get(i).format());
            }
            tvLog.setText(sb.toString());
        }
    }

    private void renderDirs() {
        llDirs.removeAllViews();
        List<SharedDir> dirs = AppState.get().getDirs();
        if (dirs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有添加共享目录");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_sub));
            llDirs.addView(empty);
            return;
        }
        for (SharedDir dir : dirs) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 8, 0, 8);

            TextView name = new TextView(this);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            name.setText(dir.name + (dir.readOnly ? "（只读）" : "（读写）"));
            name.setTextColor(ContextCompat.getColor(this, R.color.text_main));
            name.setTextSize(13);

            Button mode = new Button(this);
            mode.setText(dir.readOnly ? "改为读写" : "改为只读");
            mode.setTextSize(11);
            final SharedDir current = dir;
            mode.setOnClickListener(v -> {
                AppState.get().setReadOnly(current.id, !current.readOnly);
                refresh();
            });

            Button remove = new Button(this);
            remove.setText("移除");
            remove.setTextSize(11);
            remove.setOnClickListener(v -> {
                AppState.get().removeDir(current.id);
                refresh();
            });

            row.addView(name);
            row.addView(mode);
            row.addView(remove);
            llDirs.addView(row);
        }
    }
}
