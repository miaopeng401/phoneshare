package com.example.phoneshare;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;
import java.util.Locale;

public class FileServerService extends Service {
    private static final String CHANNEL_ID = "phoneshare_server";
    private WebServer server;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        AppState.get().init(this);
        createChannel();
        startForeground(1, buildNotification("正在启动…"));

        String ip = getLocalIp(this);
        AppState.get().setServerIp(ip);

        int port = startServer(ip);
        AppState.get().setServerPort(port > 0 ? port : 0);
        if (port > 0) {
            AppState.get().setRunning(true);
            startForeground(1, buildNotification("http://" + ip + ":" + port));
            AppState.get().addRecord("服务启动", ip + ":" + port);
        } else {
            AppState.get().setRunning(false);
            startForeground(1, buildNotification("端口被占用，启动失败"));
            AppState.get().addRecord("服务启动失败", "端口 8080-8085 均不可用");
        }

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phoneshare:server");
            try {
                wakeLock.acquire();
            } catch (Exception ignored) {
            }
        }
    }

    private int startServer(String ip) {
        for (int candidate = 8080; candidate <= 8085; candidate++) {
            try {
                WebServer web = new WebServer(this, ip, candidate);
                web.start();
                server = web;
                return candidate;
            } catch (IOException ignored) {
            }
        }
        return -1;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (server != null) {
            server.stop();
            server = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        AppState.get().setRunning(false);
        AppState.get().setServerPort(0);
        AppState.get().addRecord("服务停止", "");
        super.onDestroy();
    }

    public static String getLocalIp(Context context) {
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                int value = wifi.getConnectionInfo().getIpAddress();
                if (value != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            value & 0xff, (value >> 8) & 0xff, (value >> 16) & 0xff, (value >> 24) & 0xff);
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (ni.isLoopback() || !ni.isUp()) continue;
                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "0.0.0.0";
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
                channel.setDescription(getString(R.string.channel_desc));
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String text) {
        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder
                .setSmallIcon(R.drawable.app_icon)
                .setContentTitle(getString(R.string.notify_title))
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }
}
