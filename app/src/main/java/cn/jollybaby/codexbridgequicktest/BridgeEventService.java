package cn.jollybaby.codexbridgequicktest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class BridgeEventService extends Service {
    static final String ACTION_UNREAD = "cn.jollybaby.codexbridgequicktest.UNREAD";
    static final String EXTRA_BASE_URL = "baseUrl";
    static final String EXTRA_APP_ID = "appId";
    static final String EXTRA_SESSION_ID = "sessionId";
    static final String EXTRA_PROJECT_ID = "projectId";
    static final String EXTRA_PROJECT_NAME = "projectName";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_UPDATED_AT = "updatedAt";
    static final String EXTRA_CWD = "cwd";

    private static final String SERVICE_CHANNEL_ID = "codex_bridge_listener";
    private static final String MESSAGE_CHANNEL_ID = "codex_bridge_replies_v4";
    private static final int SERVICE_NOTIFICATION_ID = 101;
    private static final int TEST_NOTIFICATION_ID = 102;
    private static final long[] STRONG_VIBRATION_PATTERN = new long[] { 0, 450, 150, 450, 150, 800 };
    private static final int[] STRONG_VIBRATION_AMPLITUDES = new int[] { 0, 210, 0, 255, 0, 230 };

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Set<String> recentKeys = new LinkedHashSet<>();
    private Future<?> loop;
    private volatile boolean running;
    private String baseUrl = "";
    private String appId = "";

    static void start(Context context, String baseUrl, String appId) {
        Intent intent = new Intent(context, BridgeEventService.class);
        intent.putExtra(EXTRA_BASE_URL, BridgeClient.normalizeBaseUrl(baseUrl));
        intent.putExtra(EXTRA_APP_ID, appId == null ? "" : appId.trim());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, BridgeEventService.class));
    }

    static void showTestNotification(Context context) {
        createMessageChannel(context);
        Intent launch = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 2, launch, pendingFlags());
        Notification.Builder builder = notificationBuilder(context, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_codex)
            .setContentTitle("Codex 通知已开启")
            .setContentText("以后电脑 Codex 回复完成会提醒你。")
            .setStyle(new Notification.BigTextStyle().bigText("以后电脑 Codex 回复完成会提醒你，并在项目/会话上标红点。"))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis());
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_HIGH);
            builder.setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE);
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(TEST_NOTIFICATION_ID, builder.build());
            vibrateStrong(context);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String nextBaseUrl = intent == null ? "" : BridgeClient.normalizeBaseUrl(intent.getStringExtra(EXTRA_BASE_URL));
        String rawAppId = intent == null ? "" : intent.getStringExtra(EXTRA_APP_ID);
        String nextAppId = rawAppId == null ? "" : rawAppId.trim();
        if (nextBaseUrl.isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startForeground(SERVICE_NOTIFICATION_ID, buildServiceNotification("正在监听 Codex 回复"));
        synchronized (this) {
            if (nextBaseUrl.equals(baseUrl) && nextAppId.equals(appId) && running) {
                return START_STICKY;
            }
            baseUrl = nextBaseUrl;
            appId = nextAppId;
            running = false;
            if (loop != null) {
                loop.cancel(true);
            }
            running = true;
            loop = executor.submit(this::listenForever);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (loop != null) {
            loop.cancel(true);
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void listenForever() {
        while (running) {
            HttpURLConnection connection = null;
            try {
                BridgeClient client = new BridgeClient(baseUrl, appId);
                connection = client.openEventStream();
                updateForeground("监听中");
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder data = new StringBuilder();
                    String line;
                    while (running && (line = reader.readLine()) != null) {
                        if (line.isEmpty()) {
                            handleSseData(data.toString());
                            data.setLength(0);
                        } else if (line.startsWith("data:")) {
                            if (data.length() > 0) {
                                data.append('\n');
                            }
                            data.append(line.substring(5).trim());
                        }
                    }
                }
            } catch (Exception error) {
                updateForeground("连接断开，自动重连中");
                sleepQuietly(3500);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }
    }

    private void handleSseData(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject payload = new JSONObject(raw);
            if (!"bridge.mobile.unread".equals(payload.optString("type"))) {
                return;
            }
            String sessionId = payload.optString("sessionId", payload.optString("threadId"));
            if (sessionId.isEmpty()) {
                return;
            }
            String key = sessionId + "|" + payload.optString("turnId") + "|" + payload.optString("updatedAt");
            if (recentKeys.contains(key)) {
                return;
            }
            recentKeys.add(key);
            if (recentKeys.size() > 80) {
                String first = recentKeys.iterator().next();
                recentKeys.remove(first);
            }
            sendUnreadBroadcast(payload);
            showReplyNotification(payload, key);
        } catch (Exception ignored) {
            // SSE 中可能有心跳或旧版本事件，忽略即可。
        }
    }

    private void sendUnreadBroadcast(JSONObject payload) {
        Intent intent = new Intent(ACTION_UNREAD);
        intent.setPackage(getPackageName());
        intent.putExtra(EXTRA_SESSION_ID, payload.optString("sessionId", payload.optString("threadId")));
        intent.putExtra(EXTRA_PROJECT_ID, payload.optString("projectId"));
        intent.putExtra(EXTRA_PROJECT_NAME, payload.optString("projectName"));
        intent.putExtra(EXTRA_TITLE, payload.optString("title"));
        intent.putExtra(EXTRA_UPDATED_AT, payload.optString("updatedAt"));
        intent.putExtra(EXTRA_CWD, payload.optString("cwd"));
        sendBroadcast(intent);
    }

    private void showReplyNotification(JSONObject payload, String key) {
        String sessionId = payload.optString("sessionId", payload.optString("threadId"));
        String title = payload.optString("title");
        String projectName = payload.optString("projectName");
        String body = projectName.isEmpty() ? "点开继续这段 Codex 会话" : projectName + " 有新回复，点开继续";

        Intent launch = new Intent(this, MainActivity.class);
        launch.putExtra(EXTRA_SESSION_ID, sessionId);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this,
            sessionId.hashCode(),
            launch,
            pendingFlags()
        );

        createMessageChannel(this);
        Notification.Builder builder = notificationBuilder(this, MESSAGE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_codex)
            .setContentTitle(title.isEmpty() ? "Codex 回复完成" : title)
            .setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis());
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_HIGH);
        }

        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            int id = 2000 + ((key.hashCode() & 0x7fffffff) % 100000);
            manager.notify(id, builder.build());
            vibrateStrong(this);
        }
    }

    private Notification buildServiceNotification(String text) {
        Intent launch = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 1, launch, pendingFlags());
        Notification.Builder builder = notificationBuilder(this, SERVICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_codex)
            .setContentTitle("Codex Bridge")
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOngoing(true);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_LOW);
        }
        return builder.build();
    }

    private static Notification.Builder notificationBuilder(Context context, String channelId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return new Notification.Builder(context, channelId);
        }
        return new Notification.Builder(context);
    }

    private static int pendingFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    private void updateForeground(String text) {
        try {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.notify(SERVICE_NOTIFICATION_ID, buildServiceNotification(text));
            }
        } catch (Exception ignored) {
            // 前台服务通知更新失败不影响 SSE 监听。
        }
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel service = new NotificationChannel(
            SERVICE_CHANNEL_ID,
            "Codex 后台监听",
            NotificationManager.IMPORTANCE_LOW
        );
        service.setDescription("保持和电脑 Codex Bridge 的连接");
        manager.createNotificationChannel(service);

        createMessageChannel(this);
    }

    private static void createMessageChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel replies = new NotificationChannel(
            MESSAGE_CHANNEL_ID,
            "Codex 回复提醒",
            NotificationManager.IMPORTANCE_HIGH
        );
        replies.setDescription("电脑端 Codex 回复完成后提醒");
        replies.enableVibration(true);
        replies.setVibrationPattern(STRONG_VIBRATION_PATTERN);
        replies.setShowBadge(true);
        manager.createNotificationChannel(replies);
    }

    private static void vibrateStrong(Context context) {
        try {
            Vibrator vibrator = (Vibrator) context.getSystemService(VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(
                    STRONG_VIBRATION_PATTERN,
                    STRONG_VIBRATION_AMPLITUDES,
                    -1
                ));
            } else {
                vibrator.vibrate(STRONG_VIBRATION_PATTERN, -1);
            }
        } catch (Exception ignored) {
            // 系统省电/通知策略可能限制震动，通知本体仍然会发出。
        }
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
