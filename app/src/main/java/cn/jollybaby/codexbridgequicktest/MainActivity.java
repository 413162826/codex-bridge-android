package cn.jollybaby.codexbridgequicktest;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.Editable;
import android.text.Layout;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class MainActivity extends Activity {
    private static final String PREFS = "codex_bridge_android";
    private static final String LAST_SESSION_KEY = "lastSessionId";
    private static final String DEFAULT_BRIDGE_URL = "https://bridge.kevinsu.xyz";
    private static final int PORT = 4555;
    private static final int PICK_IMAGE_REQUEST = 3001;
    private static final int PICK_FILE_REQUEST = 3002;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 3003;
    private static final long RESUME_SYNC_INTERVAL_MS = 15_000L;
    private static final long DRAWER_ANIMATION_MS = 220L;
    private static final long LAUNCH_ANIMATION_MS = 420L;
    private static final long[] STRONG_VIBRATION_PATTERN = new long[] { 0, 450, 150, 450, 150, 800 };
    private static final int[] STRONG_VIBRATION_AMPLITUDES = new int[] { 0, 210, 0, 255, 0, 230 };

    private static final int PAPER = Color.rgb(239, 231, 220);
    private static final int PAPER_DEEP = Color.rgb(228, 217, 202);
    private static final int PANEL = Color.rgb(255, 253, 248);
    private static final int COMPOSER_SURFACE = Color.rgb(241, 234, 224);
    private static final int INK = Color.rgb(33, 31, 27);
    private static final int INK_SOFT = Color.rgb(81, 74, 66);
    private static final int MUTED = Color.rgb(139, 129, 116);
    private static final int LINE = Color.rgb(214, 202, 187);
    private static final int LINE_STRONG = Color.argb(51, 48, 40, 31);
    private static final int CONTROL_SOFT = Color.argb(20, 33, 31, 27);
    private static final int ACCENT = Color.rgb(54, 95, 79);
    private static final int ACCENT_SOFT = Color.rgb(225, 235, 228);
    private static final int ACCENT_INK = Color.rgb(248, 242, 232);
    private static final int PANEL_ACCENT = Color.rgb(229, 232, 226);
    private static final int USER_BUBBLE = Color.rgb(36, 33, 29);
    private static final int DANGER = Color.rgb(179, 58, 45);

    private final ExecutorService executor = Executors.newFixedThreadPool(24);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView toastView;
    private final Runnable hideToastRunnable = () -> {
        if (toastView == null) {
            return;
        }
        toastView.animate().cancel();
        toastView.animate()
            .alpha(0f)
            .setDuration(140L)
            .withEndAction(() -> {
                if (toastView != null && toastView.getAlpha() <= 0.01f) {
                    toastView.setVisibility(View.GONE);
                }
            })
            .start();
    };
    private final List<BridgeClient.ProjectSummary> projects = new ArrayList<>();
    private final List<BridgeClient.SessionSummary> sessions = new ArrayList<>();
    private final List<BridgeClient.Prompt> prompts = new ArrayList<>();
    private final List<BridgeClient.Attachment> pendingAttachments = new ArrayList<>();
    private final List<String> pendingAttachmentNames = new ArrayList<>();
    private final List<String> pendingAttachmentKinds = new ArrayList<>();
    private final Set<String> unreadSessions = new LinkedHashSet<>();
    private final Set<String> unreadProjects = new LinkedHashSet<>();
    private final Set<String> unreadSessionProjectPairs = new LinkedHashSet<>();

    private SharedPreferences prefs;
    private FrameLayout rootFrame;
    private View appContentView;
    private View launchOverlay;
    private LinearLayout topbarView;
    private LinearLayout composerView;
    private TextView titleView;
    private TextView hintView;
    private ScrollView messagesScroll;
    private LinearLayout messagesList;
    private LinearLayout welcomeView;
    private LinearLayout suggestList;
    private MaxHeightScrollView attachmentScroll;
    private AttachmentFlowLayout attachmentList;
    private LinearLayout composerPanel;
    private EditText messageInput;
    private IconButtonView moreButton;
    private IconButtonView sendButton;
    private PanelActionView imageModeButton;
    private PanelActionView attachImageButton;
    private PanelActionView attachFileButton;
    private View drawerBackdrop;
    private LinearLayout drawer;
    private View drawerBackButton;
    private TextView drawerTitle;
    private LinearLayout drawerList;
    private Button drawerNewButton;
    private LinearLayout notifyButton;
    private BellIconView notifyIcon;
    private TextView notifyLabel;
    private View settingsOverlay;
    private EditText bridgeUrlInput;
    private EditText appIdInput;
    private TextView settingsStatus;
    private BroadcastReceiver unreadReceiver;
    private ToneGenerator completionTone;
    private int systemTopInset = 0;
    private int systemBottomInset = 0;

    private String currentProjectId = "";
    private String currentProjectName = "";
    private String currentSessionId = "";
    private String currentSessionTitle = "";
    private String currentSessionProjectId = "";
    private String currentSessionCwd = "";
    private String pendingProjectId = "";
    private String launchSessionId = "";
    private boolean drawerShowsSessions = false;
    private boolean bootstrapped = false;
    private boolean imageMode = false;
    private boolean streaming = false;
    private boolean eventListenerActive = false;
    private long lastResumeSyncAt = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        setContentView(buildContent());
        installSystemInsetHandling();
        playLaunchAnimation();
        loadState();
        requestNotificationPermission();
        registerUnreadReceiver();
        handleLaunchIntent(getIntent());
        if (ensureConfigured(false)) {
            bootstrap(false);
            startEventListenerIfConfigured(false);
        } else {
            showWelcome();
            showSettings("填 Bridge 地址后开始；公网访问需要访问密钥，本机无鉴权可留空。");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNotifyButton(eventListenerActive);
        syncCatalogAfterResume();
    }

    @Override
    protected void onDestroy() {
        if (unreadReceiver != null) {
            try {
                unregisterReceiver(unreadReceiver);
            } catch (Exception ignored) {
                // 已注销时忽略。
            }
        }
        if (completionTone != null) {
            completionTone.release();
            completionTone = null;
        }
        mainHandler.removeCallbacks(hideToastRunnable);
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (settingsOverlay.getVisibility() == View.VISIBLE) {
            hideSettings();
            return;
        }
        if (drawer.getVisibility() == View.VISIBLE) {
            if (drawerShowsSessions) {
                backToProjects();
                return;
            }
            closeDrawer();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startEventListenerIfConfigured(false);
        } else if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            updateNotifyButton(false);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            return;
        }
        if (requestCode == PICK_IMAGE_REQUEST || requestCode == PICK_FILE_REQUEST) {
            if (data.getClipData() != null) {
                ClipData clip = data.getClipData();
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri uri = clip.getItemAt(i).getUri();
                    if (uri != null) {
                        addPickedAttachment(uri);
                    }
                }
            } else if (data.getData() != null) {
                addPickedAttachment(data.getData());
            }
        }
    }

    private View buildContent() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(PAPER);

        LinearLayout app = new LinearLayout(this);
        appContentView = app;
        app.setOrientation(LinearLayout.VERTICAL);
        app.setBackgroundColor(PAPER);
        app.setAlpha(0f);
        app.setTranslationY(dp(8));
        rootFrame.addView(app, new FrameLayout.LayoutParams(-1, -1));

        app.addView(buildTopbar(), new LinearLayout.LayoutParams(-1, dp(58)));
        app.addView(buildMessages(), new LinearLayout.LayoutParams(-1, 0, 1));
        app.addView(buildComposer(), new LinearLayout.LayoutParams(-1, -2));

        drawerBackdrop = new View(this);
        drawerBackdrop.setBackgroundColor(Color.argb(92, 0, 0, 0));
        drawerBackdrop.setVisibility(View.GONE);
        drawerBackdrop.setOnClickListener(v -> closeDrawer());
        rootFrame.addView(drawerBackdrop, new FrameLayout.LayoutParams(-1, -1));

        drawer = buildDrawer();
        drawer.setVisibility(View.GONE);
        int drawerWidth = Math.min(dp(334), Math.max(dp(280), getResources().getDisplayMetrics().widthPixels - dp(48)));
        FrameLayout.LayoutParams drawerLp = new FrameLayout.LayoutParams(drawerWidth, -1, Gravity.LEFT);
        rootFrame.addView(drawer, drawerLp);

        settingsOverlay = buildSettingsOverlay();
        settingsOverlay.setVisibility(View.GONE);
        rootFrame.addView(settingsOverlay, new FrameLayout.LayoutParams(-1, -1));

        toastView = buildToastView();
        FrameLayout.LayoutParams toastLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        toastLp.leftMargin = dp(24);
        toastLp.rightMargin = dp(24);
        toastLp.bottomMargin = dp(96);
        rootFrame.addView(toastView, toastLp);

        launchOverlay = buildLaunchOverlay();
        rootFrame.addView(launchOverlay, new FrameLayout.LayoutParams(-1, -1));

        return rootFrame;
    }

    private View buildLaunchOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setBackgroundColor(PAPER);

        ImageView icon = new ImageView(this);
        icon.setTag("launch-icon");
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setAlpha(0f);
        icon.setScaleX(0.92f);
        icon.setScaleY(0.92f);
        icon.setElevation(dp(10));
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(108), dp(108), Gravity.CENTER);
        overlay.addView(icon, iconLp);
        return overlay;
    }

    private void playLaunchAnimation() {
        if (appContentView == null || launchOverlay == null) {
            return;
        }

        if (!animationsEnabled()) {
            appContentView.setAlpha(1f);
            appContentView.setTranslationY(0f);
            rootFrame.removeView(launchOverlay);
            launchOverlay = null;
            return;
        }

        View launchIcon = launchOverlay.findViewWithTag("launch-icon");
        DecelerateInterpolator ease = new DecelerateInterpolator(1.7f);

        if (launchIcon != null) {
            launchIcon.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(ease)
                .start();
        }

        appContentView.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(120L)
            .setDuration(LAUNCH_ANIMATION_MS)
            .setInterpolator(ease)
            .start();

        launchOverlay.animate()
            .alpha(0f)
            .setStartDelay(330L)
            .setDuration(220L)
            .setInterpolator(ease)
            .withEndAction(() -> {
                if (launchOverlay != null) {
                    rootFrame.removeView(launchOverlay);
                    launchOverlay = null;
                }
            })
            .start();
    }

    private boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1) {
            return true;
        }
        return Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }

    private TextView buildToastView() {
        TextView view = text("", 13, Color.rgb(255, 248, 236), Typeface.NORMAL);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setSingleLine(false);
        view.setMaxLines(3);
        view.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.8f));
        view.setPadding(dp(16), dp(10), dp(16), dp(10));
        view.setBackground(shape(Color.argb(240, 35, 30, 24), 999, 0, 0));
        view.setVisibility(View.GONE);
        view.setAlpha(0f);
        return view;
    }

    private View buildTopbar() {
        LinearLayout topbar = new LinearLayout(this);
        topbarView = topbar;
        topbar.setOrientation(LinearLayout.HORIZONTAL);
        topbar.setGravity(Gravity.CENTER_VERTICAL);
        applyTopbarPadding();
        topbar.setBackground(shape(COMPOSER_SURFACE, 0, LINE, 1));

        View menu = lineIconButton("menu");
        menu.setOnClickListener(v -> openDrawer());
        topbar.addView(menu, new LinearLayout.LayoutParams(dp(44), dp(44)));

        titleView = text("Codex Chat", 17, INK, Typeface.BOLD);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        topbar.addView(titleView, new LinearLayout.LayoutParams(0, -1, 1));

        View create = lineIconButton("plus");
        create.setOnClickListener(v -> newSession(true));
        topbar.addView(create, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return topbar;
    }

    private View buildMessages() {
        messagesScroll = new ScrollView(this);
        messagesScroll.setFillViewport(true);
        messagesScroll.setBackgroundColor(PAPER);

        messagesList = new LinearLayout(this);
        messagesList.setOrientation(LinearLayout.VERTICAL);
        messagesList.setGravity(Gravity.CENTER_VERTICAL);
        messagesList.setPadding(dp(14), dp(14), dp(14), dp(18));
        messagesScroll.addView(messagesList, new ScrollView.LayoutParams(-1, -2));

        welcomeView = new LinearLayout(this);
        welcomeView.setOrientation(LinearLayout.VERTICAL);
        welcomeView.setGravity(Gravity.CENTER_HORIZONTAL);
        welcomeView.setPadding(dp(18), dp(24), dp(18), dp(32));

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.mipmap.ic_launcher);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setElevation(dp(8));
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        markLp.setMargins(0, 0, 0, dp(16));
        welcomeView.addView(mark, markLp);

        TextView h1 = text("Codex Chat", 26, INK, Typeface.BOLD);
        h1.setGravity(Gravity.CENTER);
        welcomeView.addView(h1, new LinearLayout.LayoutParams(-1, -2));

        TextView p = text("发条消息开启新会话，点左上角切换历史会话。", 14, MUTED, Typeface.NORMAL);
        p.setGravity(Gravity.CENTER);
        p.setPadding(0, dp(6), 0, dp(18));
        welcomeView.addView(p, new LinearLayout.LayoutParams(-1, -2));

        suggestList = new LinearLayout(this);
        suggestList.setOrientation(LinearLayout.VERTICAL);
        int suggestWidth = Math.max(dp(240), Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(64)));
        welcomeView.addView(suggestList, new LinearLayout.LayoutParams(suggestWidth, -2));
        messagesList.addView(welcomeView, new LinearLayout.LayoutParams(-1, -2));
        return messagesScroll;
    }

    private View buildComposer() {
        LinearLayout composer = new LinearLayout(this);
        composerView = composer;
        composer.setOrientation(LinearLayout.VERTICAL);
        applyComposerPadding();
        composer.setBackgroundColor(COMPOSER_SURFACE);
        composer.setClipToPadding(false);
        composer.setElevation(dp(UiText.COMPOSER_ELEVATION_DP));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setPadding(dp(7), dp(6), dp(6), dp(6));
        row.setBackground(shape(PANEL, 22, LINE_STRONG, 1));
        row.setElevation(dp(UiText.COMPOSER_ROW_ELEVATION_DP));

        moreButton = composerIconButton("plus", CONTROL_SOFT, INK_SOFT);
        moreButton.setOnClickListener(v -> toggleComposerPanel());
        row.addView(moreButton, new LinearLayout.LayoutParams(dp(38), dp(38)));

        messageInput = new EditText(this);
        messageInput.setHint("问 Codex 一个问题，或描述要生成的图片");
        messageInput.setTextSize(16);
        messageInput.setTextColor(INK);
        messageInput.setHintTextColor(MUTED);
        messageInput.setMinLines(1);
        messageInput.setMaxLines(Integer.MAX_VALUE);
        messageInput.setSingleLine(false);
        messageInput.setGravity(Gravity.CENTER_VERTICAL);
        messageInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        messageInput.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && composerPanel != null) {
                setComposerPanelVisible(false);
            }
        });
        messageInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                voidIgnore(value);
                voidIgnore(start);
                voidIgnore(count);
                voidIgnore(after);
            }

            @Override
            public void onTextChanged(CharSequence value, int start, int before, int count) {
                voidIgnore(value);
                voidIgnore(start);
                voidIgnore(before);
                voidIgnore(count);
                adjustMessageInputHeight();
            }

            @Override
            public void afterTextChanged(Editable value) {
                voidIgnore(value);
            }
        });
        messageInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage(messageInput.getText().toString(), imageMode ? "image" : "text");
                return true;
            }
            return false;
        });
        messageInput.setPadding(0, dp(7), 0, dp(7));
        messageInput.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, dp(38), 1);
        inputLp.setMargins(dp(8), 0, dp(8), 0);
        row.addView(messageInput, inputLp);

        sendButton = composerIconButton("send", USER_BUBBLE, Color.rgb(255, 248, 236));
        sendButton.setOnClickListener(v -> sendMessage(messageInput.getText().toString(), imageMode ? "image" : "text"));
        row.addView(sendButton, new LinearLayout.LayoutParams(dp(38), dp(38)));
        composer.addView(row, new LinearLayout.LayoutParams(-1, -2));

        composerPanel = new LinearLayout(this);
        composerPanel.setOrientation(LinearLayout.HORIZONTAL);
        composerPanel.setVisibility(View.GONE);
        composerPanel.setPadding(dp(4), dp(10), dp(4), dp(4));
        attachImageButton = panelAction("image", "图片");
        attachImageButton.setOnClickListener(v -> openPicker("image/*", PICK_IMAGE_REQUEST));
        attachFileButton = panelAction("file", "文件");
        attachFileButton.setOnClickListener(v -> openPicker("*/*", PICK_FILE_REQUEST));
        imageModeButton = panelAction("spark", "回图片");
        imageModeButton.setOnClickListener(v -> {
            setImageMode(!imageMode);
            setComposerPanelVisible(false);
        });
        composerPanel.addView(attachImageButton, panelActionLayoutParams());
        composerPanel.addView(attachFileButton, panelActionLayoutParams());
        composerPanel.addView(imageModeButton, panelActionLayoutParams());
        composer.addView(composerPanel, new LinearLayout.LayoutParams(-1, -2));

        hintView = text("", 12, MUTED, Typeface.NORMAL);
        hintView.setPadding(dp(2), dp(4), dp(2), 0);
        hintView.setVisibility(View.GONE);
        composer.addView(hintView, new LinearLayout.LayoutParams(-1, -2));

        attachmentScroll = new MaxHeightScrollView(dp(UiText.ATTACHMENT_LIST_MAX_HEIGHT_DP));
        attachmentScroll.setVerticalScrollBarEnabled(false);
        attachmentScroll.setClipToPadding(false);
        attachmentScroll.setPadding(dp(4), dp(7), dp(4), 0);
        attachmentScroll.setVisibility(View.GONE);
        attachmentList = new AttachmentFlowLayout();
        attachmentScroll.addView(attachmentList, new ScrollView.LayoutParams(-1, -2));
        composer.addView(attachmentScroll, new LinearLayout.LayoutParams(-1, -2));
        return composer;
    }

    private LinearLayout buildDrawer() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10) + systemTopInset, dp(12), dp(10) + Math.min(systemBottomInset, dp(8)));
        panel.setBackgroundColor(PAPER);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        drawerBackButton = lineIconButton("back");
        drawerBackButton.setOnClickListener(v -> backToProjects());
        head.addView(drawerBackButton, new LinearLayout.LayoutParams(dp(36), dp(36)));

        drawerTitle = text("项目", 17, INK, Typeface.BOLD);
        drawerTitle.setGravity(Gravity.CENTER);
        head.addView(drawerTitle, new LinearLayout.LayoutParams(0, -1, 1));

        View close = lineIconButton("close");
        close.setOnClickListener(v -> closeDrawer());
        head.addView(close, new LinearLayout.LayoutParams(dp(36), dp(36)));
        panel.addView(head, new LinearLayout.LayoutParams(-1, dp(52)));

        drawerNewButton = button(UiText.DRAWER_NEW_SESSION, PANEL, INK, 16);
        drawerNewButton.setBackground(shape(PANEL, 15, LINE_STRONG, 1));
        drawerNewButton.setOnClickListener(v -> newSession(true));
        LinearLayout.LayoutParams newLp = new LinearLayout.LayoutParams(-1, dp(44));
        newLp.setMargins(0, 0, 0, dp(12));
        panel.addView(drawerNewButton, newLp);

        ScrollView listScroll = new ScrollView(this);
        drawerList = new LinearLayout(this);
        drawerList.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(drawerList, new ScrollView.LayoutParams(-1, -2));
        panel.addView(listScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        notifyButton = buildNotifyButton();
        notifyButton.setOnClickListener(v -> startEventListenerIfConfigured(true));
        updateNotifyButton(false);
        LinearLayout.LayoutParams notifyLp = new LinearLayout.LayoutParams(-1, dp(40));
        notifyLp.setMargins(0, dp(10), 0, 0);
        panel.addView(notifyButton, notifyLp);

        Button settings = button("⚙ 接入设置（地址 / 访问密钥）", Color.TRANSPARENT, MUTED, 13);
        settings.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        settings.setPadding(dp(10), 0, dp(10), 0);
        settings.setOnClickListener(v -> showSettings(""));
        LinearLayout.LayoutParams settingsLp = new LinearLayout.LayoutParams(-1, dp(40));
        settingsLp.setMargins(0, dp(12), 0, 0);
        panel.addView(settings, settingsLp);
        return panel;
    }

    private View buildSettingsOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.argb(118, 33, 31, 27));
        overlay.setOnClickListener(v -> hideSettings());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        card.setBackground(shape(PANEL, 22, 0, 0));
        card.setElevation(dp(14));
        card.setOnClickListener(v -> {});

        TextView title = text("接入设置", 18, INK, Typeface.BOLD);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));

        bridgeUrlInput = input("Bridge 地址，例如 https://bridge.kevinsu.xyz");
        card.addView(field("Bridge 地址", bridgeUrlInput));

        appIdInput = input("访问密钥 appId（公网必填，本机可留空）");
        card.addView(field("访问密钥", appIdInput));

        LinearLayout row1 = horizontal();
        Button ip = button("获取 IP", ACCENT_SOFT, ACCENT, 13);
        ip.setOnClickListener(v -> fillPhoneNetworkGuess());
        Button scan = button("扫描 Bridge", ACCENT_SOFT, ACCENT, 13);
        scan.setOnClickListener(v -> scanBridge(scan));
        row1.addView(ip, new LinearLayout.LayoutParams(0, dp(40), 1));
        row1.addView(scan, new LinearLayout.LayoutParams(0, dp(40), 1));
        card.addView(row1, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = horizontal();
        Button check = button("检查连接", ACCENT_SOFT, ACCENT, 13);
        check.setOnClickListener(v -> checkConnection(check));
        Button createKey = button("创建访问密钥", ACCENT_SOFT, ACCENT, 13);
        createKey.setOnClickListener(v -> createKey(createKey));
        row2.addView(check, new LinearLayout.LayoutParams(0, dp(40), 1));
        row2.addView(createKey, new LinearLayout.LayoutParams(0, dp(40), 1));
        card.addView(row2, new LinearLayout.LayoutParams(-1, -2));

        settingsStatus = text("", 12, MUTED, Typeface.NORMAL);
        settingsStatus.setPadding(0, dp(10), 0, dp(8));
        card.addView(settingsStatus, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = horizontal();
        actions.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        Button cancel = button("取消", PANEL, INK, 14);
        cancel.setOnClickListener(v -> hideSettings());
        Button save = button("保存", USER_BUBBLE, Color.rgb(255, 248, 236), 14);
        save.setOnClickListener(v -> {
            saveState();
            if (!ensureConfigured(true)) {
                return;
            }
            hideSettings();
            bootstrap(false);
            startEventListenerIfConfigured(false);
        });
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(dp(92), dp(40));
        cancelLp.setMargins(0, 0, dp(10), 0);
        actions.addView(cancel, cancelLp);
        actions.addView(save, new LinearLayout.LayoutParams(dp(92), dp(40)));
        card.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(22), dp(20), dp(22), dp(20));
        scroll.setOnClickListener(v -> hideSettings());

        FrameLayout shell = new FrameLayout(this);
        shell.setMinimumHeight(Math.max(dp(360), getResources().getDisplayMetrics().heightPixels - dp(40)));
        shell.setOnClickListener(v -> hideSettings());
        int cardWidth = Math.min(dp(400), Math.max(dp(280), getResources().getDisplayMetrics().widthPixels - dp(32)));
        shell.addView(card, new FrameLayout.LayoutParams(cardWidth, -2, Gravity.CENTER));

        scroll.addView(shell, new ScrollView.LayoutParams(-1, -2));
        overlay.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        return overlay;
    }

    private void configureSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(COMPOSER_SURFACE);
            getWindow().setNavigationBarColor(COMPOSER_SURFACE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void installSystemInsetHandling() {
        if (rootFrame == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT_WATCH) {
            applySystemInsets(statusBarHeight(), 0);
            return;
        }
        rootFrame.setOnApplyWindowInsetsListener((view, insets) -> {
            applySystemInsets(insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        rootFrame.post(rootFrame::requestApplyInsets);
    }

    private void applySystemInsets(int top, int bottom) {
        int resolvedTop = top > 0 ? top : statusBarHeight();
        int resolvedBottom = Math.max(0, bottom);
        if (resolvedTop == systemTopInset && resolvedBottom == systemBottomInset) {
            return;
        }
        systemTopInset = resolvedTop;
        systemBottomInset = resolvedBottom;
        applyTopbarPadding();
        applyComposerPadding();
        applyDrawerPadding();
    }

    private void applyTopbarPadding() {
        if (topbarView == null) {
            return;
        }
        topbarView.setPadding(dp(10), systemTopInset + dp(5), dp(10), dp(5));
        ViewGroup.LayoutParams lp = topbarView.getLayoutParams();
        if (lp != null) {
            int height = dp(52) + systemTopInset;
            if (lp.height != height) {
                lp.height = height;
                topbarView.setLayoutParams(lp);
            }
        }
    }

    private void applyComposerPadding() {
        if (composerView == null) {
            return;
        }
        int cappedBottomInset = Math.min(systemBottomInset, dp(4));
        composerView.setPadding(dp(12), dp(6), dp(12), dp(3) + cappedBottomInset);
    }

    private void applyDrawerPadding() {
        if (drawer == null) {
            return;
        }
        drawer.setPadding(dp(12), dp(10) + systemTopInset, dp(12), dp(10) + Math.min(systemBottomInset, dp(8)));
    }

    private int statusBarHeight() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resourceId > 0 ? getResources().getDimensionPixelSize(resourceId) : 0;
    }

    private void loadState() {
        bridgeUrlInput.setText(prefs.getString("bridgeUrl", DEFAULT_BRIDGE_URL));
        appIdInput.setText(prefs.getString("appId", ""));
        currentSessionId = prefs.getString(LAST_SESSION_KEY, "");
        currentSessionCwd = prefs.getString("lastSessionCwd", "");
        unreadSessions.clear();
        unreadSessions.addAll(prefs.getStringSet("unreadSessions", Collections.emptySet()));
        unreadProjects.clear();
        unreadProjects.addAll(prefs.getStringSet("unreadProjects", Collections.emptySet()));
        unreadSessionProjectPairs.clear();
        unreadSessionProjectPairs.addAll(prefs.getStringSet("unreadSessionProjects", Collections.emptySet()));
        rebuildUnreadProjectsFromPairs();
        renderAttachments();
        renderDrawer();
        renderPrompts();
    }

    private void saveState() {
        prefs.edit()
            .putString("bridgeUrl", normalizedBridgeUrl())
            .putString("appId", appIdInput.getText().toString().trim())
            .putString(LAST_SESSION_KEY, currentSessionId)
            .putString("lastSessionCwd", currentSessionCwd)
            .apply();
    }

    private void saveUnreadState() {
        prefs.edit()
            .putStringSet("unreadSessions", new LinkedHashSet<>(unreadSessions))
            .putStringSet("unreadProjects", new LinkedHashSet<>(unreadProjects))
            .putStringSet("unreadSessionProjects", new LinkedHashSet<>(unreadSessionProjectPairs))
            .apply();
    }

    private void registerUnreadReceiver() {
        unreadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handleUnreadIntent(intent);
            }
        };
        IntentFilter filter = new IntentFilter(BridgeEventService.ACTION_UNREAD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unreadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(unreadReceiver, filter);
        }
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        boolean configChanged = applyLaunchConfig(intent.getData());

        String id = firstNonEmpty(
            intent.getStringExtra(BridgeEventService.EXTRA_SESSION_ID),
            queryParam(intent.getData(), "sessionId"),
            queryParam(intent.getData(), "threadId")
        );
        if (!id.isEmpty()) {
            launchSessionId = id;
        }

        if (configChanged) {
            saveState();
        }

        boolean hasLaunchSession = !launchSessionId.isEmpty();
        if (!bootstrapped) {
            if (configChanged || hasLaunchSession) {
                setHint(hasLaunchSession ? "正在打开链接里的会话..." : "已从链接更新接入设置");
            }
            return;
        }

        if (!ensureConfigured(false)) {
            if (configChanged) {
                showSettings("链接已更新接入设置，请检查 Bridge 地址。");
            }
            return;
        }

        if (configChanged) {
            setHint(hasLaunchSession ? "正在打开链接里的会话..." : "已从链接更新接入设置");
            bootstrap(false);
            startEventListenerIfConfigured(false);
        } else if (hasLaunchSession) {
            openSessionById(launchSessionId, true);
            launchSessionId = "";
        }
    }

    private boolean applyLaunchConfig(Uri data) {
        if (data == null) {
            return false;
        }
        boolean changed = false;

        String rawBaseUrl = firstNonEmpty(queryParam(data, "baseUrl"), queryParam(data, "bridge"));
        if (!rawBaseUrl.isEmpty()) {
            String normalized = BridgeClient.normalizeBaseUrl(rawBaseUrl);
            if (!normalized.isEmpty() && !normalized.equals(normalizedBridgeUrl())) {
                bridgeUrlInput.setText(normalized);
                changed = true;
            }
        }

        String appId = firstNonEmpty(queryParam(data, "appId"), queryParam(data, "accessKey"));
        if (!appId.isEmpty() && !appId.equals(appIdInput.getText().toString().trim())) {
            appIdInput.setText(appId);
            changed = true;
        }

        return changed;
    }

    private String queryParam(Uri data, String name) {
        if (data == null || name == null) {
            return "";
        }
        try {
            String value = data.getQueryParameter(name);
            return value == null ? "" : value.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private String firstNonEmpty(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private void handleUnreadIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        String id = intent.getStringExtra(BridgeEventService.EXTRA_SESSION_ID);
        if (id == null || id.trim().isEmpty()) {
            return;
        }
        id = id.trim();
        if (id.equals(currentSessionId)) {
            setHint("当前会话有新回复，正在刷新");
            openSessionById(id, true);
            return;
        }
        unreadSessions.add(id);
        String projectId = firstNonEmpty(intent.getStringExtra(BridgeEventService.EXTRA_PROJECT_ID));
        String cwd = firstNonEmpty(intent.getStringExtra(BridgeEventService.EXTRA_CWD));
        String updatedAt = firstNonEmpty(intent.getStringExtra(BridgeEventService.EXTRA_UPDATED_AT), isoNow());
        String title = firstNonEmpty(intent.getStringExtra(BridgeEventService.EXTRA_TITLE), "Codex 回复完成");
        BridgeClient.ProjectSummary project = BridgeClient.findProjectForSession(projects, projectId, cwd);
        String resolvedProjectId = project == null ? projectId : project.id;
        if (!resolvedProjectId.isEmpty()) {
            addUnreadProjectPair(id, resolvedProjectId);
            markUnreadActivity(id, resolvedProjectId, title, updatedAt);
        }
        rebuildUnreadProjectsFromPairs();
        saveUnreadState();
        renderDrawer();
        toast(title);
    }

    private void markUnreadActivity(String sessionId, String projectId, String title, String updatedAt) {
        for (int i = 0; i < projects.size(); i++) {
            BridgeClient.ProjectSummary project = projects.get(i);
            if (project.id.equals(projectId)) {
                projects.set(i, new BridgeClient.ProjectSummary(
                    project.id,
                    project.name,
                    project.path,
                    Math.max(project.conversationCount, 1),
                    updatedAt
                ));
                break;
            }
        }
        BridgeClient.sortProjectsByActivity(projects);

        if (!drawerShowsSessions || !projectId.equals(currentProjectId)) {
            return;
        }
        boolean found = false;
        for (int i = 0; i < sessions.size(); i++) {
            if (sessions.get(i).id.equals(sessionId)) {
                sessions.set(i, new BridgeClient.SessionSummary(sessionId, title, "codex-history", 0, updatedAt, "Codex 回复完成"));
                found = true;
                break;
            }
        }
        if (!found) {
            sessions.add(0, new BridgeClient.SessionSummary(sessionId, title, "codex-history", 0, updatedAt, "Codex 回复完成"));
        }
        BridgeClient.sortSessionsByActivity(sessions);
    }

    private void bootstrap(boolean keepCurrent) {
        if (!ensureConfigured(false)) {
            return;
        }
        setHint("正在同步项目和会话...");
        executor.execute(() -> {
            try {
                BridgeClient.MobileBootstrap data = client().mobileBootstrap();
                runOnUi(() -> {
                    bootstrapped = true;
                    projects.clear();
                    projects.addAll(data.projects);
                    BridgeClient.sortProjectsByActivity(projects);
                    prompts.clear();
                    prompts.addAll(data.prompts);
                    renderPrompts();
                    renderDrawer();
                    setHint("");
                    if (!launchSessionId.isEmpty()) {
                        openSessionById(launchSessionId, true);
                        launchSessionId = "";
                    } else if (!keepCurrent && data.defaultSession != null && !data.defaultSession.id.isEmpty()) {
                        openSessionObject(data.defaultSession);
                    } else if (!keepCurrent && currentSessionId.isEmpty()) {
                        newSession(false);
                    }
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    String message = friendlyBridgeError(error);
                    setHint("同步失败：" + message);
                    showSettings(message);
                });
            }
        });
    }

    private void syncCatalogAfterResume() {
        if (!bootstrapped || streaming || !ensureConfigured(false)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastResumeSyncAt < RESUME_SYNC_INTERVAL_MS) {
            return;
        }
        lastResumeSyncAt = now;
        executor.execute(() -> {
            try {
                BridgeClient.MobileBootstrap data = client().mobileBootstrap();
                runOnUi(() -> {
                    projects.clear();
                    projects.addAll(data.projects);
                    BridgeClient.sortProjectsByActivity(projects);
                    prompts.clear();
                    prompts.addAll(data.prompts);
                    renderPrompts();
                    renderDrawer();
                    startEventListenerIfConfigured(false);
                });
            } catch (Exception ignored) {
                // 前台恢复同步不能打断当前聊天；失败留给下一次手动刷新或启动同步处理。
            }
        });
    }

    private void openProject(BridgeClient.ProjectSummary project) {
        if (streaming) {
            toast("正在回复中，稍候再切换");
            return;
        }
        currentProjectId = project.id;
        currentProjectName = project.name;
        drawerShowsSessions = true;
        sessions.clear();
        renderDrawerLoading("加载中...");
        executor.execute(() -> {
            try {
                List<BridgeClient.SessionSummary> data = client().listMobileProjectSessions(project.id);
                runOnUi(() -> {
                    sessions.clear();
                    sessions.addAll(data);
                    BridgeClient.sortSessionsByActivity(sessions);
                    renderDrawer();
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    sessions.clear();
                    renderDrawer();
                    toast("历史会话读取失败：" + error.getMessage());
                });
            }
        });
    }

    private void backToProjects() {
        drawerShowsSessions = false;
        currentProjectId = "";
        currentProjectName = "";
        renderDrawer();
    }

    private void openSessionById(String id, boolean quiet) {
        openSessionById(id, "", quiet);
    }

    private void openSessionById(String id, String source, boolean quiet) {
        if (id == null || id.trim().isEmpty()) {
            return;
        }
        if (streaming) {
            if (!quiet) toast("正在回复中，稍候再切换");
            return;
        }
        String target = id.trim();
        setHint("正在打开会话...");
        executor.execute(() -> {
            try {
                BridgeClient.SessionDetail detail = client().getMobileSession(target, source);
                runOnUi(() -> {
                    setHint("");
                    openSessionObject(detail);
                    closeDrawer();
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    setHint("");
                    if (!quiet) toast(friendlyBridgeError(error));
                });
            }
        });
    }

    private void openSessionObject(BridgeClient.SessionDetail detail) {
        currentSessionId = detail.id;
        currentSessionTitle = detail.name == null || detail.name.isEmpty() ? "Codex Chat" : detail.name;
        currentSessionProjectId = detail.projectId == null || detail.projectId.isEmpty()
            ? (drawerShowsSessions ? currentProjectId : "")
            : detail.projectId;
        currentSessionCwd = detail.cwd == null ? "" : detail.cwd;
        BridgeClient.ProjectSummary inferred = BridgeClient.findProjectForSession(projects, currentSessionProjectId, currentSessionCwd);
        if (inferred != null) {
            currentSessionProjectId = inferred.id;
        }
        pendingProjectId = "";
        unreadSessions.remove(currentSessionId);
        removeUnreadProjectPairForSession(currentSessionId);
        rebuildUnreadProjectsFromPairs();
        saveUnreadState();
        saveState();
        clearMessages();
        titleView.setText(currentSessionTitle);
        boolean hasMessage = false;
        for (BridgeClient.ChatMessage message : detail.messages) {
            if ("assistant".equals(message.role) && (message.text == null || message.text.trim().isEmpty())) {
                continue;
            }
            addHistoryBubble(message);
            hasMessage = true;
        }
        if (hasMessage) hideWelcome();
        else showWelcome();
        renderDrawer();
        scrollToBottom();
    }

    private void addUnreadProjectPair(String sessionId, String projectId) {
        if (sessionId == null || sessionId.trim().isEmpty() || projectId == null || projectId.trim().isEmpty()) {
            return;
        }
        removeUnreadProjectPairForSession(sessionId.trim());
        unreadSessionProjectPairs.add(sessionId.trim() + "\t" + projectId.trim());
    }

    private void removeUnreadProjectPairForSession(String sessionId) {
        if (sessionId == null || sessionId.trim().isEmpty()) {
            return;
        }
        String prefix = sessionId.trim() + "\t";
        List<String> remove = new ArrayList<>();
        for (String pair : unreadSessionProjectPairs) {
            if (pair.startsWith(prefix)) {
                remove.add(pair);
            }
        }
        unreadSessionProjectPairs.removeAll(remove);
    }

    private void rebuildUnreadProjectsFromPairs() {
        unreadProjects.clear();
        for (String pair : unreadSessionProjectPairs) {
            int index = pair.indexOf('\t');
            if (index >= 0 && index + 1 < pair.length()) {
                unreadProjects.add(pair.substring(index + 1));
            }
        }
    }

    private void newSession(boolean focus) {
        if (streaming) {
            toast("正在回复中，稍候再新建");
            return;
        }
        currentSessionId = "";
        boolean inProject = drawerShowsSessions && !currentProjectId.isEmpty();
        if (!inProject) {
            currentSessionTitle = "选择项目后新建";
            currentSessionProjectId = "";
            currentSessionCwd = "";
            pendingProjectId = "";
            clearMessages();
            clearAttachments();
            showWelcome();
            titleView.setText(currentSessionTitle);
            setHint("请先从左上角选择项目，再在该项目新建对话");
            if (focus) {
                openDrawer();
            }
            return;
        }
        currentSessionTitle = inProject ? "新对话 · " + currentProjectName : "Codex Chat";
        currentSessionProjectId = inProject ? currentProjectId : "";
        currentSessionCwd = "";
        pendingProjectId = inProject ? currentProjectId : "";
        clearMessages();
        clearAttachments();
        showWelcome();
        titleView.setText(currentSessionTitle);
        closeDrawer();
        if (focus) {
            messageInput.requestFocus();
        }
    }

    private void sendMessage(String rawText, String mode) {
        String text = rawText == null ? "" : rawText.trim();
        if (streaming) {
            return;
        }
        if (!ensureConfigured(true)) {
            return;
        }
        if (text.isEmpty() && pendingAttachments.isEmpty()) {
            setHint("先输入消息或添加附件");
            return;
        }
        String targetSession = currentSessionId;
        String targetProject = targetSession.isEmpty() ? firstNonEmpty(pendingProjectId, currentSessionProjectId, currentProjectId) : "";
        if (targetSession.isEmpty() && targetProject.isEmpty()) {
            setHint("请先从左上角选择项目，再在该项目新建对话");
            openDrawer();
            return;
        }

        List<BridgeClient.Attachment> files = new ArrayList<>(pendingAttachments);
        List<String> fileLabels = attachmentLabels(files);
        setComposerPanelVisible(false);
        messageInput.setText("");
        clearAttachments();
        hideWelcome();
        setStreaming(true);
        addUserBubble(text.isEmpty() ? "（附件）" : text, fileLabels);
        BubbleView assistant = addAssistantBubble("", true);
        StringBuilder assistantText = new StringBuilder();
        Set<String> assistantImages = new LinkedHashSet<>();
        boolean[] completed = { false };

        executor.execute(() -> {
            try {
                client().streamMobileChat(targetSession, targetProject, text, mode, files, (event, payload) -> {
                    if ("session".equals(event)) {
                        String id = payload.optString("sessionId");
                        String cwd = payload.optString("cwd");
                        runOnUi(() -> {
                            if (!id.isEmpty()) {
                                currentSessionId = id;
                                currentSessionTitle = currentSessionTitleFromCwd(cwd);
                                currentSessionCwd = cwd;
                                if (!targetProject.isEmpty()) {
                                    currentSessionProjectId = targetProject;
                                } else {
                                    BridgeClient.ProjectSummary inferred = BridgeClient.findProjectForSession(projects, currentSessionProjectId, currentSessionCwd);
                                    if (inferred != null) {
                                        currentSessionProjectId = inferred.id;
                                    }
                                }
                                pendingProjectId = "";
                                titleView.setText(currentSessionTitle);
                                saveState();
                            }
                        });
                    } else if ("delta".equals(event)) {
                        String delta = payload.optString("delta");
                        assistantText.append(delta);
                        runOnUi(() -> {
                            assistant.setText(assistantText.toString());
                            assistant.setPending(false);
                            scrollIfNearBottom();
                        });
                    } else if ("image".equals(event)) {
                        String src = payload.optString("dataUrl", payload.optString("url"));
                        if (!src.isEmpty() && assistantImages.add(src)) {
                            runOnUi(() -> {
                                assistant.addImage(src);
                                scrollIfNearBottom();
                            });
                        }
                    } else if ("notice".equals(event)) {
                        runOnUi(() -> setHint(payload.optString("message", "连接波动，正在继续...")));
                    } else if ("error".equals(event)) {
                        runOnUi(() -> assistant.setError(payload.optString("message", "Codex 调用失败")));
                    } else if ("done".equals(event)) {
                        completed[0] = BridgeClient.isCompletedStatus(payload.optString("status"));
                        String finalText = payload.optString("finalText");
                        if (assistantText.length() == 0 && !finalText.isEmpty()) {
                            assistantText.append(finalText);
                            runOnUi(() -> assistant.setText(finalText));
                        }
                    }
                });
            } catch (Exception error) {
                String message = friendlyBridgeError(error);
                runOnUi(() -> {
                    if (assistantText.length() == 0) {
                        assistant.setError(message);
                    } else {
                        toast(message);
                    }
                });
            } finally {
                runOnUi(() -> {
                    assistant.setPending(false);
                    setStreaming(false);
                    setImageMode(false);
                    setHint("");
                    if (completed[0]) {
                        markCurrentActivity(isoNow(), text);
                        notifyTurnComplete();
                    }
                    scrollToBottom();
                });
            }
        });
    }

    private void markCurrentActivity(String at, String text) {
        if (currentSessionId.isEmpty()) {
            return;
        }
        String title = currentSessionTitle == null || currentSessionTitle.isEmpty() || "Codex Chat".equals(currentSessionTitle)
            ? safeTitle(text)
            : currentSessionTitle;
        BridgeClient.ProjectSummary owner = BridgeClient.findProjectForSession(projects, currentSessionProjectId, currentSessionCwd);
        if (owner != null) {
            currentSessionProjectId = owner.id;
        }

        if (!currentSessionProjectId.isEmpty()) {
            boolean foundSession = false;
            for (int i = 0; i < sessions.size(); i++) {
                if (sessions.get(i).id.equals(currentSessionId)) {
                    sessions.set(i, new BridgeClient.SessionSummary(currentSessionId, title, "bridge", 0, at, text));
                    foundSession = true;
                    break;
                }
            }
            if (!foundSession && currentProjectId.equals(currentSessionProjectId)) {
                sessions.add(0, new BridgeClient.SessionSummary(currentSessionId, title, "bridge", 0, at, text));
            }
            BridgeClient.sortSessionsByActivity(sessions);
        }

        for (int i = 0; i < projects.size(); i++) {
            BridgeClient.ProjectSummary project = projects.get(i);
            if (project.id.equals(currentSessionProjectId)) {
                projects.set(i, new BridgeClient.ProjectSummary(project.id, project.name, project.path, Math.max(project.conversationCount, 1), at));
                break;
            }
        }
        BridgeClient.sortProjectsByActivity(projects);
        renderDrawer();
    }

    private String safeTitle(String text) {
        String value = text == null ? "" : text.trim().replace('\n', ' ');
        if (value.isEmpty()) {
            return currentProjectName == null || currentProjectName.isEmpty() ? "对话" : currentProjectName;
        }
        return value.length() > 24 ? value.substring(0, 24) + "..." : value;
    }

    private String isoNow() {
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        return iso.format(new Date());
    }

    private String currentSessionTitleFromCwd(String cwd) {
        if (!currentSessionTitle.isEmpty() && !"Codex Chat".equals(currentSessionTitle)) {
            return currentSessionTitle;
        }
        if (currentProjectName != null && !currentProjectName.isEmpty()) {
            return currentProjectName;
        }
        String value = cwd == null ? "" : cwd.replace('\\', '/');
        int index = value.lastIndexOf('/');
        return index >= 0 && index + 1 < value.length() ? value.substring(index + 1) : "Codex Chat";
    }

    private void addHistoryBubble(BridgeClient.ChatMessage message) {
        List<String> urls = new ArrayList<>(message.imageUrls);
        for (String localPath : message.localImagePaths) {
            urls.add(BridgeClient.sessionFileUrl(normalizedBridgeUrl(), currentSessionId, localPath));
        }
        BubbleView bubble = "user".equals(message.role) ? addUserBubble(message.text, Collections.emptyList()) : addAssistantBubble(message.text, false);
        for (String url : urls) {
            bubble.addImage(url);
        }
    }

    private BubbleView addUserBubble(String text, List<String> fileNames) {
        BubbleView bubble = addBubble("user", text, true, false);
        for (String fileName : fileNames) {
            bubble.addFile(fileName);
        }
        return bubble;
    }

    private BubbleView addAssistantBubble(String text, boolean pending) {
        return addBubble("assistant", text, false, pending);
    }

    private BubbleView addBubble(String role, String value, boolean mine, boolean pending) {
        hideWelcome();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(mine ? Gravity.RIGHT : Gravity.LEFT);
        row.setPadding(0, dp(5), 0, dp(5));

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        bubble.setBackground(bubbleShape(mine));

        TextView body = text(value == null || value.isEmpty() ? (pending ? "▋" : "") : value, 15, mine ? Color.rgb(248, 242, 232) : INK, Typeface.NORMAL);
        configureBubbleText(body);
        bubble.addView(body, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout files = new LinearLayout(this);
        files.setOrientation(LinearLayout.VERTICAL);
        bubble.addView(files, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout images = new LinearLayout(this);
        images.setOrientation(LinearLayout.VERTICAL);
        bubble.addView(images, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams bubbleLp = new LinearLayout.LayoutParams(-2, -2);
        bubbleLp.setMargins(mine ? dp(48) : 0, 0, mine ? 0 : dp(48), 0);
        row.addView(bubble, bubbleLp);
        bubble.setOnLongClickListener(v -> {
            copyBubbleText(role, body);
            return true;
        });
        messagesList.addView(row, new LinearLayout.LayoutParams(-1, -2));
        scrollToBottom();
        return new BubbleView(body, files, images, pending);
    }

    private void configureBubbleText(TextView body) {
        body.setTextIsSelectable(true);
        body.setSingleLine(false);
        body.setHorizontallyScrolling(false);
        body.setEllipsize(null);
        body.setMaxLines(Integer.MAX_VALUE);
        body.setMaxWidth(Math.max(dp(220), getResources().getDisplayMetrics().widthPixels - dp(86)));
        body.setLineSpacing(0, 1.28f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            body.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
            body.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL);
        }
    }

    private void copyBubbleText(String role, TextView body) {
        String value = body.getText() == null ? "" : body.getText().toString();
        if (value.trim().isEmpty() || "▋".contentEquals(value)) {
            toast("暂无可复制文本");
            return;
        }
        copyToClipboard("assistant".equals(role) ? "Codex 回复" : "我的消息", value);
    }

    private void clearMessages() {
        messagesList.removeAllViews();
        messagesList.addView(welcomeView, new LinearLayout.LayoutParams(-1, -2));
    }

    private void hideWelcome() {
        welcomeView.setVisibility(View.GONE);
        if (messagesList != null) {
            messagesList.setGravity(Gravity.TOP);
        }
    }

    private void showWelcome() {
        welcomeView.setVisibility(View.VISIBLE);
        if (messagesList != null) {
            messagesList.setGravity(Gravity.CENTER_VERTICAL);
        }
    }

    private void renderPrompts() {
        if (suggestList == null) {
            return;
        }
        suggestList.removeAllViews();
        List<BridgeClient.Prompt> source = prompts.isEmpty() && !bootstrapped ? defaultPrompts() : prompts;
        for (BridgeClient.Prompt prompt : source.subList(0, Math.min(3, source.size()))) {
            Button btn = button(prompt.text, PANEL, INK, 14);
            btn.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            btn.setPadding(dp(14), 0, dp(14), 0);
            btn.setBackground(shape(PANEL, 14, LINE, 1));
            btn.setOnClickListener(v -> sendMessage(prompt.text, prompt.mode));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(44));
            lp.setMargins(0, 0, 0, dp(8));
            suggestList.addView(btn, lp);
        }
    }

    private List<BridgeClient.Prompt> defaultPrompts() {
        List<BridgeClient.Prompt> out = new ArrayList<>();
        out.add(new BridgeClient.Prompt("summary", "用一句话总结当前项目结构。", "text"));
        out.add(new BridgeClient.Prompt("image", "一张简洁的科技感工作台插画", "image"));
        out.add(new BridgeClient.Prompt("code", "帮我写一个快速排序的示例。", "text"));
        return out;
    }

    private void renderDrawer() {
        if (drawerList == null) {
            return;
        }
        drawerList.removeAllViews();
        drawerBackButton.setVisibility(drawerShowsSessions ? View.VISIBLE : View.INVISIBLE);
        drawerTitle.setText(drawerShowsSessions ? currentProjectName : "项目");
        drawerNewButton.setText(drawerShowsSessions ? UiText.DRAWER_NEW_SESSION : "选择项目后新建");
        drawerNewButton.setAlpha(drawerShowsSessions ? 1f : 0.58f);

        if (drawerShowsSessions) {
            drawerList.addView(drawerThreadNewItem());
            if (sessions.isEmpty()) {
                drawerList.addView(emptyText("该项目还没有历史会话。"));
                return;
            }
            for (BridgeClient.SessionSummary session : sessions) {
                View item = drawerSessionItem(
                    displayName(session.name, "无标题对话"),
                    BridgeClient.sessionActivityAt(session).isEmpty() ? "暂无时间" : "最近 " + formatSessionTime(BridgeClient.sessionActivityAt(session)),
                    sessionPreview(session),
                    session.id.equals(currentSessionId),
                    unreadSessions.contains(session.id)
                );
                item.setOnClickListener(v -> openSessionById(session.id, session.source, false));
                drawerList.addView(item);
            }
            return;
        }

        if (projects.isEmpty()) {
            drawerList.addView(emptyText(ensureConfigured(false) ? "正在加载项目..." : "先完成接入设置。"));
            return;
        }
        for (BridgeClient.ProjectSummary project : projects) {
            View item = drawerProjectItem(
                displayName(project.name, project.id),
                project.lastActivity.isEmpty() ? "暂无对话" : "最近 " + formatSessionTime(project.lastActivity),
                project.conversationCount + " 段",
                unreadProjects.contains(project.id),
                project.conversationCount == 0
            );
            item.setOnClickListener(v -> openProject(project));
            drawerList.addView(item);
        }
    }

    private View drawerThreadNewItem() {
        Button item = button(UiText.DRAWER_PROJECT_NEW_SESSION, PAPER, ACCENT, 14);
        item.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        item.setPadding(dp(14), 0, dp(14), 0);
        item.setBackground(dashedShape(Color.TRANSPARENT, 15, LINE_STRONG, 1, 6, 4));
        item.setOnClickListener(v -> newSession(true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(44));
        lp.setMargins(0, 0, 0, dp(8));
        item.setLayoutParams(lp);
        return item;
    }

    private void renderDrawerLoading(String value) {
        drawerList.removeAllViews();
        drawerTitle.setText(currentProjectName);
        drawerBackButton.setVisibility(View.VISIBLE);
        drawerList.addView(emptyText(value));
    }

    private View drawerSessionItem(String title, String time, String preview, boolean active, boolean unread) {
        LinearLayout card = drawerCard(active);
        LinearLayout titleRow = horizontal();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        if (unread) {
            titleRow.addView(unreadDot());
        }
        TextView name = text(title, 14, INK, Typeface.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout meta = horizontal();
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView timeView = text(time, 12, MUTED, Typeface.BOLD);
        timeView.setSingleLine(true);
        meta.addView(timeView, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(-1, -2);
        metaLp.setMargins(0, dp(6), 0, 0);
        card.addView(meta, metaLp);

        if (!preview.isEmpty()) {
            TextView previewView = text(preview, 12, MUTED, Typeface.NORMAL);
            previewView.setSingleLine(true);
            previewView.setEllipsize(TextUtils.TruncateAt.END);
            previewView.setAlpha(0.76f);
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-1, -2);
            previewLp.setMargins(0, dp(4), 0, 0);
            card.addView(previewView, previewLp);
        }
        return card;
    }

    private View drawerProjectItem(String title, String time, String count, boolean unread, boolean muted) {
        LinearLayout card = drawerCard(false);
        if (muted) {
            card.setAlpha(UiText.DRAWER_MUTED_PROJECT_ALPHA);
        }
        LinearLayout titleRow = horizontal();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        if (unread) {
            titleRow.addView(unreadDot());
        }
        TextView name = text(title, 14, INK, Typeface.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        IconButtonView chev = new IconButtonView("chevron").setForeground(MUTED);
        chev.setClickable(false);
        chev.setFocusable(false);
        titleRow.addView(chev, new LinearLayout.LayoutParams(dp(28), dp(24)));
        card.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout meta = horizontal();
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView timeView = text(time, 12, MUTED, Typeface.BOLD);
        timeView.setSingleLine(true);
        timeView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(timeView, new LinearLayout.LayoutParams(0, -2, 1));
        TextView countView = text(count, 11, ACCENT, Typeface.BOLD);
        countView.setGravity(Gravity.CENTER);
        countView.setPadding(dp(7), dp(2), dp(7), dp(2));
        countView.setBackground(shape(ACCENT_SOFT, 14, 0, 0));
        meta.addView(countView, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(-1, -2);
        metaLp.setMargins(0, dp(6), 0, 0);
        card.addView(meta, metaLp);
        return card;
    }

    private LinearLayout drawerCard(boolean active) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(13), dp(11), dp(13), dp(11));
        item.setMinimumHeight(dp(66));
        item.setBackground(shape(active ? ACCENT_SOFT : PANEL, 15, active ? ACCENT : LINE, 1));
        item.setClickable(true);
        item.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        item.setLayoutParams(lp);
        return item;
    }

    private TextView emptyText(String value) {
        TextView view = text(value, 14, MUTED, Typeface.NORMAL);
        view.setPadding(dp(8), dp(14), dp(8), dp(14));
        return view;
    }

    private View unreadDot() {
        View dot = new View(this);
        dot.setBackground(shape(DANGER, 999, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(8), dp(8));
        lp.setMargins(0, 0, dp(8), 0);
        dot.setLayoutParams(lp);
        return dot;
    }

    private void openDrawer() {
        drawerShowsSessions = false;
        renderDrawer();
        float offset = drawerOffset();
        drawer.animate().cancel();
        drawerBackdrop.animate().cancel();
        drawer.setTranslationX(-offset);
        drawerBackdrop.setVisibility(View.VISIBLE);
        drawerBackdrop.setAlpha(0f);
        drawer.setVisibility(View.VISIBLE);
        drawer.animate()
            .translationX(0f)
            .setDuration(DRAWER_ANIMATION_MS)
            .start();
        drawerBackdrop.animate()
            .alpha(1f)
            .setDuration(DRAWER_ANIMATION_MS)
            .start();
    }

    private void closeDrawer() {
        if (drawer == null || drawer.getVisibility() != View.VISIBLE) {
            return;
        }
        float offset = drawerOffset();
        drawer.animate().cancel();
        drawerBackdrop.animate().cancel();
        drawer.animate()
            .translationX(-offset)
            .setDuration(DRAWER_ANIMATION_MS)
            .withEndAction(() -> drawer.setVisibility(View.GONE))
            .start();
        drawerBackdrop.animate()
            .alpha(0f)
            .setDuration(DRAWER_ANIMATION_MS)
            .withEndAction(() -> drawerBackdrop.setVisibility(View.GONE))
            .start();
    }

    private float drawerOffset() {
        if (drawer == null) {
            return dp(320);
        }
        int width = drawer.getWidth();
        if (width <= 0 && drawer.getLayoutParams() != null) {
            width = drawer.getLayoutParams().width;
        }
        return Math.max(dp(280), width);
    }

    private void toggleComposerPanel() {
        setComposerPanelVisible(composerPanel.getVisibility() != View.VISIBLE);
    }

    private void setComposerPanelVisible(boolean visible) {
        if (composerPanel != null) {
            composerPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (moreButton != null) {
            moreButton.setRotation(visible ? 45f : 0f);
            moreButton.setCircleStyle(visible ? ACCENT : CONTROL_SOFT, visible ? ACCENT_INK : INK_SOFT);
        }
    }

    private void adjustMessageInputHeight() {
        if (messageInput == null) {
            return;
        }
        messageInput.post(() -> {
            int lines = Math.max(1, messageInput.getLineCount());
            int target = Math.min(dp(UiText.MESSAGE_INPUT_MAX_HEIGHT_DP), dp(38) + (lines - 1) * dp(23));
            messageInput.setVerticalScrollBarEnabled(target >= dp(UiText.MESSAGE_INPUT_MAX_HEIGHT_DP));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) messageInput.getLayoutParams();
            if (lp != null && lp.height != target) {
                lp.height = target;
                messageInput.setLayoutParams(lp);
            }
        });
    }

    private void setImageMode(boolean value) {
        imageMode = value;
        imageModeButton.setIcon("spark");
        imageModeButton.setActive(value);
        setHint(value ? "本轮将请求 Codex 回图片" : "");
    }

    private void setStreaming(boolean value) {
        streaming = value;
        if (value) {
            setComposerPanelVisible(false);
        }
        messageInput.setEnabled(!value);
        sendButton.setEnabled(!value);
        sendButton.setAlpha(value ? 0.42f : 1f);
        moreButton.setEnabled(!value);
        attachImageButton.setEnabled(!value);
        attachFileButton.setEnabled(!value);
        imageModeButton.setEnabled(!value);
        setHint(value ? "Codex 正在回复..." : "");
    }

    private void openPicker(String type, int requestCode) {
        if (!ensureConfigured(true)) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(type);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, requestCode);
    }

    private void addPickedAttachment(Uri uri) {
        if (pendingAttachments.size() >= 8) {
            toast("最多添加 8 个附件");
            return;
        }
        setHint("正在读取附件...");
        executor.execute(() -> {
            try {
                byte[] bytes = readAllBytes(uri);
                String mimeType = getContentResolver().getType(uri);
                if (mimeType == null || mimeType.trim().isEmpty()) {
                    mimeType = "application/octet-stream";
                }
                final String pickedMimeType = mimeType;
                String fileName = guessFileName(uri, pickedMimeType);
                String dataUrl = "data:" + pickedMimeType + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
                BridgeClient.Attachment attachment = new BridgeClient.Attachment(fileName, pickedMimeType, dataUrl);
                runOnUi(() -> {
                    if (pendingAttachments.size() >= 8) {
                        toast("最多添加 8 个附件");
                        setHint("");
                        return;
                    }
                    pendingAttachments.add(attachment);
                    pendingAttachmentNames.add(fileName);
                    pendingAttachmentKinds.add(attachmentKind(pickedMimeType));
                    renderAttachments();
                    setComposerPanelVisible(false);
                    setHint("");
                });
            } catch (Exception error) {
                runOnUi(() -> setHint("附件读取失败：" + error.getMessage()));
            }
        });
    }

    private void renderAttachments() {
        if (attachmentList == null) {
            return;
        }
        attachmentList.removeAllViews();
        if (attachmentScroll != null) {
            attachmentScroll.setVisibility(pendingAttachmentNames.isEmpty() ? View.GONE : View.VISIBLE);
        }
        for (int i = 0; i < pendingAttachmentNames.size(); i++) {
            final int index = i;
            Button chip = button(attachmentChipLabel(i), ACCENT_SOFT, ACCENT, 12);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(48)));
            chip.setOnClickListener(v -> {
                pendingAttachmentNames.remove(index);
                pendingAttachments.remove(index);
                pendingAttachmentKinds.remove(index);
                renderAttachments();
            });
            attachmentList.addView(chip, new ViewGroup.LayoutParams(-2, dp(34)));
        }
    }

    private void clearAttachments() {
        pendingAttachments.clear();
        pendingAttachmentNames.clear();
        pendingAttachmentKinds.clear();
        renderAttachments();
    }

    private List<String> attachmentLabels(List<BridgeClient.Attachment> attachments) {
        List<String> labels = new ArrayList<>();
        for (BridgeClient.Attachment attachment : attachments) {
            labels.add(attachmentKind(attachment.mimeType) + " · " + attachment.name);
        }
        return labels;
    }

    private String attachmentChipLabel(int index) {
        String kind = index < pendingAttachmentKinds.size() ? pendingAttachmentKinds.get(index) : "文件";
        String name = index < pendingAttachmentNames.size() ? pendingAttachmentNames.get(index) : "attachment";
        return kind + " · " + name;
    }

    private String attachmentKind(String mimeType) {
        return mimeType != null && mimeType.toLowerCase(Locale.ROOT).startsWith("image/") ? "图片" : "文件";
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, NOTIFICATION_PERMISSION_REQUEST);
        }
    }

    private boolean startEventListenerIfConfigured(boolean userAction) {
        String baseUrl = normalizedBridgeUrl();
        String appId = appIdInput.getText().toString().trim();
        if (baseUrl.isEmpty()) {
            updateNotifyButton(false);
            if (userAction) {
                showSettings("先填 Bridge 地址；公网访问需要访问密钥。");
            }
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotificationPermission();
            if (userAction) {
                toast("请先允许通知权限");
            }
            updateNotifyButton(false);
            return false;
        }
        BridgeEventService.start(this, baseUrl, appId);
        updateNotifyButton(true);
        if (userAction) {
            notifyTurnComplete();
            BridgeEventService.showTestNotification(this);
            toast("通知已开启");
        }
        return true;
    }

    private void checkConnection(Button button) {
        String baseUrl = normalizedBridgeUrl();
        if (baseUrl.isEmpty()) {
            settingsStatus.setText("先填写 Bridge 地址");
            return;
        }
        setBusy(button, "检查中...", true);
        executor.execute(() -> {
            try {
                BridgeClient.HealthResult health = client().health();
                runOnUi(() -> {
                    setBusy(button, "检查连接", false);
                    saveState();
                    settingsStatus.setText(health.ok ? "Bridge OK，Codex " + (health.codexStarted ? "已启动" : "未启动") : "Bridge 返回异常");
                    bootstrap(false);
                    startEventListenerIfConfigured(false);
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    setBusy(button, "检查连接", false);
                    settingsStatus.setText("连接失败：" + friendlyBridgeError(error));
                });
            }
        });
    }

    private void createKey(Button button) {
        String baseUrl = normalizedBridgeUrl();
        if (baseUrl.isEmpty()) {
            settingsStatus.setText("先填写 Bridge 地址");
            return;
        }
        setBusy(button, "创建中...", true);
        executor.execute(() -> {
            try {
                String appId = new BridgeClient(baseUrl, appIdInput.getText().toString().trim()).createAppId();
                runOnUi(() -> {
                    setBusy(button, "创建访问密钥", false);
                    appIdInput.setText(appId);
                    copyToClipboard("访问密钥", appId);
                    saveState();
                    settingsStatus.setText("访问密钥已创建并复制");
                    bootstrap(false);
                    startEventListenerIfConfigured(false);
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    setBusy(button, "创建访问密钥", false);
                    settingsStatus.setText("创建失败：" + friendlyBridgeError(error));
                });
            }
        });
    }

    private void fillPhoneNetworkGuess() {
        String ip = findLocalIpv4();
        if (ip.isEmpty()) {
            settingsStatus.setText("未发现局域网 IPv4");
            return;
        }
        String[] parts = ip.split("\\.");
        if (parts.length == 4) {
            bridgeUrlInput.setText("http://" + parts[0] + "." + parts[1] + "." + parts[2] + ".1:" + PORT);
        }
        settingsStatus.setText("当前手机 IP：" + ip);
    }

    private void scanBridge(Button button) {
        String ip = findLocalIpv4();
        if (ip.isEmpty()) {
            settingsStatus.setText("没有可扫描的局域网 IP");
            return;
        }
        setBusy(button, "扫描中...", true);
        settingsStatus.setText("扫描 " + ip.substring(0, ip.lastIndexOf('.') + 1) + "1-254");
        executor.execute(() -> {
            try {
                List<String> candidates = BridgeClient.subnetCandidates(ip, PORT);
                ExecutorCompletionService<String> completion = new ExecutorCompletionService<>(executor);
                for (String candidate : candidates) {
                    completion.submit(() -> {
                        try {
                            BridgeClient.HealthResult health = new BridgeClient(candidate).health(450);
                            return health.ok ? candidate : "";
                        } catch (Exception ignored) {
                            return "";
                        }
                    });
                }
                String found = "";
                for (int i = 0; i < candidates.size(); i++) {
                    Future<String> future = completion.take();
                    String value = future.get();
                    if (!value.isEmpty()) {
                        found = value;
                        break;
                    }
                }
                String result = found;
                runOnUi(() -> {
                    setBusy(button, "扫描 Bridge", false);
                    if (result.isEmpty()) {
                        settingsStatus.setText("未扫到 Bridge，请确认电脑端监听 0.0.0.0:4555");
                    } else {
                        bridgeUrlInput.setText(result);
                        saveState();
                        settingsStatus.setText("发现 Bridge：" + result);
                    }
                });
            } catch (Exception error) {
                runOnUi(() -> {
                    setBusy(button, "扫描 Bridge", false);
                    settingsStatus.setText("扫描失败：" + error.getMessage());
                });
            }
        });
    }

    private boolean ensureConfigured(boolean showError) {
        if (normalizedBridgeUrl().isEmpty()) {
            if (showError) showSettings("先填写 Bridge 地址。");
            return false;
        }
        return true;
    }

    private BridgeClient client() {
        return new BridgeClient(normalizedBridgeUrl(), appIdInput.getText().toString().trim());
    }

    private String normalizedBridgeUrl() {
        return BridgeClient.normalizeBaseUrl(bridgeUrlInput.getText().toString());
    }

    private void showSettings(String message) {
        settingsStatus.setText(message == null ? "" : message);
        settingsOverlay.setVisibility(View.VISIBLE);
    }

    private String friendlyBridgeError(Exception error) {
        String message = error == null || error.getMessage() == null ? "Bridge 调用失败" : error.getMessage();
        boolean missingAppId = appIdInput != null && appIdInput.getText().toString().trim().isEmpty();
        return BridgeClient.friendlyErrorMessage(message, missingAppId);
    }

    private void updateNotifyButton(boolean active) {
        eventListenerActive = active;
        if (notifyButton == null || notifyLabel == null || notifyIcon == null) {
            return;
        }
        String label = active ? UiText.NOTIFY_LISTENING : UiText.NOTIFY_READY;
        int color = active ? ACCENT : INK_SOFT;
        notifyLabel.setText(label);
        notifyLabel.setTextColor(color);
        notifyIcon.setTint(color);
        notifyButton.setContentDescription(label);
        notifyButton.setEnabled(true);
        notifyButton.setAlpha(1f);
        notifyButton.setBackground(shape(active ? ACCENT_SOFT : PANEL, 14, LINE, 1));
    }

    private boolean canPostNotifications() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void notifyTurnComplete() {
        playCompletionTone();
        vibrateCompletion();
    }

    private void playCompletionTone() {
        try {
            if (completionTone == null) {
                completionTone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55);
            }
            completionTone.startTone(ToneGenerator.TONE_PROP_ACK, 120);
        } catch (Exception ignored) {
            // 某些系统会限制提示音初始化，失败时保留震动即可。
        }
    }

    private void vibrateCompletion() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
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
            // 没有震动权限或系统省电限制时静默降级。
        }
    }

    private void hideSettings() {
        settingsOverlay.setVisibility(View.GONE);
    }

    private void setHint(String value) {
        String text = value == null ? "" : value;
        hintView.setText(text);
        hintView.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void toast(String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        if (toastView == null) {
            Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
            return;
        }
        mainHandler.removeCallbacks(hideToastRunnable);
        toastView.animate().cancel();
        toastView.setText(value);
        toastView.setVisibility(View.VISIBLE);
        toastView.setAlpha(0f);
        toastView.bringToFront();
        toastView.animate()
            .alpha(1f)
            .setDuration(120L)
            .withEndAction(null)
            .start();
        mainHandler.postDelayed(hideToastRunnable, 2800L);
    }

    private void scrollToBottom() {
        messagesScroll.post(() -> messagesScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void scrollIfNearBottom() {
        int remaining = messagesScroll.getChildAt(0).getBottom() - (messagesScroll.getHeight() + messagesScroll.getScrollY());
        if (remaining < dp(180)) {
            scrollToBottom();
        }
    }

    private Bitmap downloadBitmap(String imageUrl) throws Exception {
        if (isDataImageUrl(imageUrl)) {
            return decodeDataImage(imageUrl);
        }
        HttpURLConnection connection = (HttpURLConnection) new URL(imageUrl).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("User-Agent", BridgeClient.USER_AGENT);
        String appId = appIdInput.getText().toString().trim();
        if (!appId.isEmpty() && imageUrl.startsWith(normalizedBridgeUrl())) {
            connection.setRequestProperty("Authorization", "Bearer " + appId);
            connection.setRequestProperty("X-Codex-App-Id", appId);
        }
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code);
        }
        try (InputStream stream = connection.getInputStream()) {
            Bitmap bitmap = BitmapFactory.decodeStream(stream);
            if (bitmap == null) {
                throw new IllegalStateException("无法解析图片");
            }
            return bitmap;
        } finally {
            connection.disconnect();
        }
    }

    private boolean isDataImageUrl(String imageUrl) {
        return imageUrl != null && imageUrl.regionMatches(true, 0, "data:image/", 0, "data:image/".length());
    }

    private Bitmap decodeDataImage(String imageUrl) {
        int comma = imageUrl == null ? -1 : imageUrl.indexOf(',');
        if (comma < 0 || !imageUrl.substring(0, comma).toLowerCase(Locale.ROOT).contains(";base64")) {
            throw new IllegalStateException("图片数据格式不支持");
        }
        byte[] bytes = Base64.decode(imageUrl.substring(comma + 1), Base64.DEFAULT);
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bitmap == null) {
            throw new IllegalStateException("无法解析图片");
        }
        return bitmap;
    }

    private void loadImageInto(ImageView imageView, String imageUrl) {
        executor.execute(() -> {
            try {
                Bitmap bitmap = downloadBitmap(imageUrl);
                runOnUi(() -> showBitmap(imageView, bitmap));
            } catch (Exception error) {
                runOnUi(() -> imageView.setContentDescription("图片加载失败：" + error.getMessage()));
            }
        });
    }

    private void showBitmap(ImageView imageView, Bitmap bitmap) {
        imageView.setImageBitmap(bitmap);
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int available = Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(84));
        int targetHeight = dp(220);
        if (width > 0 && height > 0) {
            targetHeight = Math.round((float) available * height / width);
            targetHeight = Math.max(dp(96), targetHeight);
        }
        if (imageView.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) imageView.getLayoutParams();
            lp.width = available;
            lp.height = targetHeight;
            imageView.setLayoutParams(lp);
        }
    }

    private void openImage(String url) {
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        if (isDataImageUrl(url) || url.startsWith(normalizedBridgeUrl())) {
            toast("图片已在会话中显示，长按可复制链接");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception error) {
            copyToClipboard("图片链接", url);
        }
    }

    private byte[] readAllBytes(Uri uri) throws Exception {
        try (InputStream stream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (stream == null) {
                throw new IllegalStateException("无法读取附件");
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) >= 0) {
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private String guessFileName(Uri uri, String mimeType) {
        String last = uri.getLastPathSegment();
        String extension = ".bin";
        if ("image/png".equalsIgnoreCase(mimeType)) extension = ".png";
        else if ("image/jpeg".equalsIgnoreCase(mimeType)) extension = ".jpg";
        else if ("image/webp".equalsIgnoreCase(mimeType)) extension = ".webp";
        else if ("image/gif".equalsIgnoreCase(mimeType)) extension = ".gif";
        else if ("application/pdf".equalsIgnoreCase(mimeType)) extension = ".pdf";
        else if ("text/plain".equalsIgnoreCase(mimeType)) extension = ".txt";
        if (last == null || last.trim().isEmpty()) {
            return "phone-file" + extension;
        }
        String clean = last.replaceAll("[^a-zA-Z0-9._-]+", "-");
        return clean.contains(".") ? clean : clean + extension;
    }

    private String findLocalIpv4() {
        try {
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface item : interfaces) {
                if (!item.isUp() || item.isLoopback()) {
                    continue;
                }
                for (java.net.InetAddress address : Collections.list(item.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            return "";
        }
        return "";
    }

    private String formatSessionTime(String value) {
        long millis = parseIsoMillis(value);
        if (millis <= 0) {
            return "未知";
        }
        Date date = new Date(millis);
        Date now = new Date();
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        if (day.format(date).equals(day.format(now))) {
            return new SimpleDateFormat("今天 HH:mm", Locale.CHINA).format(date);
        }
        SimpleDateFormat year = new SimpleDateFormat("yyyy", Locale.CHINA);
        if (year.format(date).equals(year.format(now))) {
            return new SimpleDateFormat("M月d日", Locale.CHINA).format(date);
        }
        return new SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(date);
    }

    private long parseIsoMillis(String value) {
        if (value == null || value.trim().isEmpty()) {
            return 0;
        }
        String clean = value.trim().replaceFirst("\\.\\d{1,9}Z$", "Z");
        try {
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date parsed = iso.parse(clean);
            return parsed == null ? 0 : parsed.getTime();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String sessionPreview(BridgeClient.SessionSummary session) {
        if (session == null) {
            return "";
        }
        String preview = safePreview(session.lastMessageText);
        String title = displayName(session.name, "无标题对话");
        return preview.equals(title) ? "" : preview;
    }

    private String safePreview(String value) {
        String text = value == null ? "" : value.trim().replace('\n', ' ');
        if (text.isEmpty()) {
            return "";
        }
        return text.length() > 32 ? text.substring(0, 32) + "..." : text;
    }

    private String displayName(String value, String fallback) {
        String text = value == null ? "" : value.trim();
        return text.isEmpty() ? fallback : text;
    }

    private void copyToClipboard(String label, String value) {
        ClipboardManager manager = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager != null && value != null && !value.isEmpty()) {
            manager.setPrimaryClip(ClipData.newPlainText(label, value));
            toast("已复制");
        }
    }

    private LinearLayout field(String label, EditText input) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(14), 0, 0);
        box.addView(text(label, 13, MUTED, Typeface.NORMAL), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(44));
        lp.setMargins(0, dp(6), 0, 0);
        box.addView(input, lp);
        return box;
    }

    private EditText input(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setTextColor(INK);
        input.setHintTextColor(MUTED);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(shape(PAPER, 13, LINE, 1));
        return input;
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, 0);
        return row;
    }

    private Button iconButton(String value) {
        Button button = button(value, Color.TRANSPARENT, INK, 20);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setBackground(shape(Color.TRANSPARENT, 14, 0, 0));
        return button;
    }

    private View lineIconButton(String icon) {
        return new IconButtonView(icon);
    }

    private IconButtonView composerIconButton(String icon, int background, int foreground) {
        IconButtonView button = new IconButtonView(icon);
        button.setCircleStyle(background, foreground);
        return button;
    }

    private PanelActionView panelAction(String icon, String label) {
        return new PanelActionView(icon, label);
    }

    private LinearLayout.LayoutParams panelActionLayoutParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(72), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private Button button(String value, int background, int foreground, int sp) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextSize(sp);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(foreground);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setBackground(shape(background, 16, LINE, background == Color.TRANSPARENT ? 0 : 1));
        return button;
    }

    private LinearLayout buildNotifyButton() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(shape(PANEL, 14, LINE, 1));

        notifyIcon = new BellIconView();
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(17), dp(17));
        iconLp.setMargins(0, 0, dp(8), 0);
        row.addView(notifyIcon, iconLp);

        notifyLabel = text(UiText.NOTIFY_READY, 13, INK_SOFT, Typeface.BOLD);
        notifyLabel.setIncludeFontPadding(false);
        row.addView(notifyLabel, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, style);
        view.setLineSpacing(0, 1.14f);
        return view;
    }

    private GradientDrawable shape(int color, int radius, int strokeColor, int strokeWidthDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidthDp > 0) {
            drawable.setStroke(dp(strokeWidthDp), strokeColor);
        }
        return drawable;
    }

    private GradientDrawable dashedShape(int color, int radius, int strokeColor, int strokeWidthDp, int dashWidthDp, int dashGapDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (strokeWidthDp > 0) {
            drawable.setStroke(dp(strokeWidthDp), strokeColor, dp(dashWidthDp), dp(dashGapDp));
        }
        return drawable;
    }

    private GradientDrawable bubbleShape(boolean mine) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(mine ? USER_BUBBLE : PANEL);
        float wide = dp(18);
        float tight = dp(7);
        drawable.setCornerRadii(mine
            ? new float[] { wide, wide, wide, wide, tight, tight, wide, wide }
            : new float[] { wide, wide, wide, wide, wide, wide, tight, tight });
        if (!mine) {
            drawable.setStroke(dp(1), LINE);
        }
        return drawable;
    }

    private final class IconButtonView extends View {
        private final String icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int backgroundColor = Color.TRANSPARENT;
        private int foregroundColor = INK;
        private boolean circular = false;

        IconButtonView(String icon) {
            super(MainActivity.this);
            this.icon = icon;
            setClickable(true);
            setFocusable(true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            bgPaint.setStyle(Paint.Style.FILL);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        IconButtonView setCircleStyle(int background, int foreground) {
            this.circular = true;
            this.backgroundColor = background;
            this.foregroundColor = foreground;
            invalidate();
            return this;
        }

        IconButtonView setForeground(int foreground) {
            this.foregroundColor = foreground;
            invalidate();
            return this;
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            float cx = width / 2f;
            float cy = height / 2f;
            bgPaint.setColor(circular ? backgroundColor : CONTROL_SOFT);
            if (circular) {
                float inset = 0f;
                canvas.drawRoundRect(inset, inset, width - inset, height - inset, width / 2f, height / 2f, bgPaint);
            } else if (isPressed()) {
                float inset = dp(2);
                canvas.drawRoundRect(inset, inset, width - inset, height - inset, dp(14), dp(14), bgPaint);
            }
            paint.setColor(foregroundColor);
            fillPaint.setColor(foregroundColor);
            if ("menu".equals(icon)) {
                float half = dp(9);
                canvas.drawLine(cx - half, cy - dp(6), cx + half, cy - dp(6), paint);
                canvas.drawLine(cx - half, cy, cx + half, cy, paint);
                canvas.drawLine(cx - half, cy + dp(6), cx + half, cy + dp(6), paint);
                return;
            }
            if ("plus".equals(icon)) {
                float half = dp(9);
                canvas.drawLine(cx, cy - half, cx, cy + half, paint);
                canvas.drawLine(cx - half, cy, cx + half, cy, paint);
                return;
            }
            if ("back".equals(icon)) {
                canvas.drawLine(cx + dp(5), cy - dp(8), cx - dp(4), cy, paint);
                canvas.drawLine(cx - dp(4), cy, cx + dp(5), cy + dp(8), paint);
                return;
            }
            if ("chevron".equals(icon)) {
                canvas.drawLine(cx - dp(3), cy - dp(7), cx + dp(4), cy, paint);
                canvas.drawLine(cx + dp(4), cy, cx - dp(3), cy + dp(7), paint);
                return;
            }
            if ("close".equals(icon)) {
                float half = dp(7);
                canvas.drawLine(cx - half, cy - half, cx + half, cy + half, paint);
                canvas.drawLine(cx + half, cy - half, cx - half, cy + half, paint);
                return;
            }
            if ("send".equals(icon)) {
                Path path = new Path();
                path.moveTo(cx - dp(9), cy);
                path.lineTo(cx + dp(9), cy - dp(8));
                path.lineTo(cx + dp(2), cy);
                path.lineTo(cx + dp(9), cy + dp(8));
                path.close();
                canvas.drawPath(path, fillPaint);
            }
        }
    }

    private final class PanelIconView extends View {
        private String icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PanelIconView(String icon) {
            super(MainActivity.this);
            this.icon = icon;
            paint.setColor(ACCENT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            setBackground(shape(ACCENT_SOFT, 13, 0, 0));
        }

        void setIcon(String icon) {
            this.icon = icon;
            invalidate();
        }

        void setTint(int color) {
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            if ("image".equals(icon)) {
                float left = cx - dp(9);
                float top = cy - dp(8);
                float right = cx + dp(9);
                float bottom = cy + dp(8);
                Path frame = new Path();
                frame.moveTo(left, top);
                frame.lineTo(right, top);
                frame.lineTo(right, bottom);
                frame.lineTo(left, bottom);
                frame.close();
                canvas.drawPath(frame, paint);
                Path hills = new Path();
                hills.moveTo(left, cy + dp(5));
                hills.lineTo(cx - dp(5), cy);
                hills.lineTo(cx - dp(1), cy + dp(4));
                hills.lineTo(cx + dp(5), cy - dp(3));
                hills.lineTo(right, cy + dp(5));
                canvas.drawPath(hills, paint);
                return;
            }
            if ("file".equals(icon)) {
                Path page = new Path();
                page.moveTo(cx - dp(7), cy - dp(10));
                page.lineTo(cx + dp(2), cy - dp(10));
                page.lineTo(cx + dp(8), cy - dp(4));
                page.lineTo(cx + dp(8), cy + dp(10));
                page.lineTo(cx - dp(7), cy + dp(10));
                page.close();
                canvas.drawPath(page, paint);
                canvas.drawLine(cx + dp(2), cy - dp(10), cx + dp(2), cy - dp(4), paint);
                canvas.drawLine(cx + dp(2), cy - dp(4), cx + dp(8), cy - dp(4), paint);
                canvas.drawLine(cx - dp(3), cy + dp(2), cx + dp(4), cy + dp(2), paint);
                canvas.drawLine(cx - dp(3), cy + dp(6), cx + dp(2), cy + dp(6), paint);
                return;
            }
            if ("spark".equals(icon)) {
                Path star = new Path();
                star.moveTo(cx, cy - dp(10));
                star.lineTo(cx + dp(3), cy - dp(3));
                star.lineTo(cx + dp(10), cy - dp(2));
                star.lineTo(cx + dp(5), cy + dp(3));
                star.lineTo(cx + dp(6), cy + dp(10));
                star.lineTo(cx, cy + dp(6));
                star.lineTo(cx - dp(6), cy + dp(10));
                star.lineTo(cx - dp(5), cy + dp(3));
                star.lineTo(cx - dp(10), cy - dp(2));
                star.lineTo(cx - dp(3), cy - dp(3));
                star.close();
                canvas.drawPath(star, paint);
            }
        }
    }

    private final class BellIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int tint = INK_SOFT;

        BellIconView() {
            super(MainActivity.this);
            paint.setColor(tint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setTint(int color) {
            tint = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setColor(tint);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;

            Path bell = new Path();
            bell.moveTo(cx - dp(7), cy + dp(4));
            bell.lineTo(cx - dp(5), cy + dp(1));
            bell.lineTo(cx - dp(5), cy - dp(2));
            bell.cubicTo(cx - dp(5), cy - dp(8), cx + dp(5), cy - dp(8), cx + dp(5), cy - dp(2));
            bell.lineTo(cx + dp(5), cy + dp(1));
            bell.lineTo(cx + dp(7), cy + dp(4));
            bell.close();
            canvas.drawPath(bell, paint);

            Path clapper = new Path();
            clapper.moveTo(cx - dp(3), cy + dp(7));
            clapper.cubicTo(cx - dp(2), cy + dp(10), cx + dp(2), cy + dp(10), cx + dp(3), cy + dp(7));
            canvas.drawPath(clapper, paint);
        }
    }

    private final class MaxHeightScrollView extends ScrollView {
        private final int maxHeightPx;

        MaxHeightScrollView(int maxHeightPx) {
            super(MainActivity.this);
            this.maxHeightPx = maxHeightPx;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int limitedHeight = View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, limitedHeight);
        }
    }

    private final class AttachmentFlowLayout extends ViewGroup {
        AttachmentFlowLayout() {
            super(MainActivity.this);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthMode = View.MeasureSpec.getMode(widthMeasureSpec);
            int widthSize = View.MeasureSpec.getSize(widthMeasureSpec);
            int horizontalGap = dp(6);
            int verticalGap = dp(6);
            int availableWidth = widthMode == View.MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE
                : Math.max(0, widthSize - getPaddingLeft() - getPaddingRight());
            int lineWidth = 0;
            int lineHeight = 0;
            int measuredWidth = 0;
            int measuredHeight = getPaddingTop() + getPaddingBottom();

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == View.GONE) {
                    continue;
                }
                measureChild(child, widthMeasureSpec, heightMeasureSpec);
                if (child.getMeasuredWidth() > availableWidth) {
                    int exactWidth = View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.EXACTLY);
                    int childHeight = getChildMeasureSpec(heightMeasureSpec, getPaddingTop() + getPaddingBottom(), child.getLayoutParams().height);
                    child.measure(exactWidth, childHeight);
                }
                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();
                boolean wrap = lineWidth > 0 && lineWidth + horizontalGap + childWidth > availableWidth;
                if (wrap) {
                    measuredWidth = Math.max(measuredWidth, lineWidth);
                    measuredHeight += lineHeight + verticalGap;
                    lineWidth = childWidth;
                    lineHeight = childHeight;
                } else {
                    lineWidth = lineWidth == 0 ? childWidth : lineWidth + horizontalGap + childWidth;
                    lineHeight = Math.max(lineHeight, childHeight);
                }
            }

            measuredWidth = Math.max(measuredWidth, lineWidth);
            if (lineHeight > 0) {
                measuredHeight += lineHeight;
            }
            int resolvedWidth = widthMode == View.MeasureSpec.EXACTLY
                ? widthSize
                : measuredWidth + getPaddingLeft() + getPaddingRight();
            setMeasuredDimension(
                resolveSize(resolvedWidth, widthMeasureSpec),
                resolveSize(measuredHeight, heightMeasureSpec)
            );
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            voidIgnore(changed);
            voidIgnore(left);
            voidIgnore(top);
            voidIgnore(bottom);
            int horizontalGap = dp(6);
            int verticalGap = dp(6);
            int contentLeft = getPaddingLeft();
            int contentRight = right - left - getPaddingRight();
            int x = contentLeft;
            int y = getPaddingTop();
            int lineHeight = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == View.GONE) {
                    continue;
                }
                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();
                if (x > contentLeft && x + childWidth > contentRight) {
                    x = contentLeft;
                    y += lineHeight + verticalGap;
                    lineHeight = 0;
                }
                child.layout(x, y, x + childWidth, y + childHeight);
                x += childWidth + horizontalGap;
                lineHeight = Math.max(lineHeight, childHeight);
            }
        }
    }

    private void setBusy(Button button, String value, boolean busy) {
        button.setEnabled(!busy);
        button.setText(value);
    }

    private void runOnUi(Runnable runnable) {
        mainHandler.post(runnable);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void voidIgnore(Object value) {
        if (value != null) {
            // 保持调用点语义清晰。
        }
    }

    private final class BubbleView {
        private final TextView body;
        private final LinearLayout files;
        private final LinearLayout images;
        private final Runnable pendingBlinkRunnable;
        private boolean pendingBlink = false;
        private boolean pendingVisible = true;

        BubbleView(TextView body, LinearLayout files, LinearLayout images, boolean pending) {
            this.body = body;
            this.files = files;
            this.images = images;
            this.pendingBlinkRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!pendingBlink || !"▋".contentEquals(BubbleView.this.body.getText())) {
                        return;
                    }
                    pendingVisible = !pendingVisible;
                    BubbleView.this.body.setAlpha(pendingVisible ? 0.42f : 0f);
                    mainHandler.postDelayed(this, 520);
                }
            };
            setPending(pending);
        }

        void setText(String value) {
            stopPendingBlink();
            body.setText(value == null || value.isEmpty() ? "" : value);
            body.setTextColor(INK);
            body.setAlpha(1f);
        }

        void setPending(boolean pending) {
            if (pending && (body.getText() == null || body.getText().length() == 0)) {
                body.setText("▋");
                body.setTextColor(MUTED);
                startPendingBlink();
            } else if (!pending && "▋".contentEquals(body.getText())) {
                stopPendingBlink();
                body.setText("");
            } else if (!pending) {
                stopPendingBlink();
            }
        }

        void setError(String value) {
            stopPendingBlink();
            body.setText(value == null || value.isEmpty() ? "Codex 调用失败" : value);
            body.setTextColor(DANGER);
            body.setAlpha(1f);
        }

        private void startPendingBlink() {
            pendingBlink = true;
            pendingVisible = true;
            body.setAlpha(0.42f);
            mainHandler.removeCallbacks(pendingBlinkRunnable);
            mainHandler.postDelayed(pendingBlinkRunnable, 520);
        }

        private void stopPendingBlink() {
            pendingBlink = false;
            mainHandler.removeCallbacks(pendingBlinkRunnable);
            body.setAlpha(1f);
        }

        void addFile(String label) {
            TextView chip = text(label, 12, ACCENT, Typeface.BOLD);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(Math.max(dp(160), getResources().getDisplayMetrics().widthPixels - dp(128)));
            chip.setPadding(dp(8), dp(4), dp(8), dp(4));
            chip.setBackground(shape(ACCENT_SOFT, 14, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, dp(6), 0, 0);
            files.addView(chip, lp);
        }

        void addImage(String url) {
            ImageView image = new ImageView(MainActivity.this);
            image.setAdjustViewBounds(true);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription("生成的图片");
            image.setBackground(shape(PAPER_DEEP, 12, 0, 0));
            image.setOnClickListener(v -> openImage(url));
            image.setOnLongClickListener(v -> {
                copyToClipboard("图片链接", url);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(160));
            lp.setMargins(0, dp(10), 0, 0);
            images.addView(image, lp);
            loadImageInto(image, url);
        }
    }

    private final class PanelActionView extends LinearLayout {
        private final PanelIconView iconView;
        private final TextView labelView;

        PanelActionView(String icon, String label) {
            super(MainActivity.this);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setPadding(dp(4), dp(7), dp(4), dp(7));
            setContentDescription(label);
            setBackground(shape(PANEL, 16, LINE, 1));
            setOnTouchListener((view, event) -> {
                if (!isEnabled()) {
                    return false;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    animate().scaleX(0.98f).scaleY(0.98f).setDuration(70L).start();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    animate().scaleX(1f).scaleY(1f).setDuration(110L).start();
                }
                return false;
            });

            iconView = new PanelIconView(icon);
            addView(iconView, new LinearLayout.LayoutParams(dp(34), dp(34)));

            labelView = text(label, 13, INK_SOFT, Typeface.BOLD);
            labelView.setGravity(Gravity.CENTER);
            labelView.setIncludeFontPadding(false);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-2, -2);
            labelLp.setMargins(0, dp(7), 0, 0);
            addView(labelView, labelLp);
        }

        void setIcon(String icon) {
            iconView.setIcon(icon);
        }

        void setActive(boolean active) {
            setBackground(shape(active ? PANEL_ACCENT : PANEL, 16, active ? ACCENT : LINE, 1));
            labelView.setTextColor(active ? ACCENT : INK_SOFT);
            iconView.setTint(ACCENT);
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            iconView.setEnabled(enabled);
            labelView.setEnabled(enabled);
            if (!enabled) {
                animate().cancel();
                setScaleX(1f);
                setScaleY(1f);
            }
        }
    }
}
