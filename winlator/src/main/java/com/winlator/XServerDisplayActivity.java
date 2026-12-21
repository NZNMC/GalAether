package com.winlator;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.alsaserver.ALSAClient;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ActiveWindowsDialog;
import com.winlator.contentdialog.AudioDriverConfigDialog;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.DXVKConfigDialog;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.contentdialog.ScreenEffectDialog;
import com.winlator.contentdialog.TurnipConfigDialog;
import com.winlator.contentdialog.VKD3DConfigDialog;
import com.winlator.contentdialog.VirGLConfigDialog;
import com.winlator.contentdialog.WineD3DConfigDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GalAetherPcLocale;
import com.winlator.core.GeneralComponents;
import com.winlator.core.KeyValueSet;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.PcDiagnosis;
import android.view.PixelCopy;
import android.graphics.Bitmap;
import com.winlator.core.ProcessHelper;
import com.winlator.core.StringUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.Win32AppWorkarounds;
import com.winlator.core.WineInfo;
import com.winlator.core.WineInstaller;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineStartMenuCreator;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.services.ForegroundService;
import com.winlator.widget.FrameRating;
import com.winlator.widget.InputControlsView;
import com.winlator.widget.MagnifierView;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.winhandler.TaskManagerDialog;
import com.winlator.winhandler.WinHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.XEnvironment;
import com.winlator.xenvironment.components.ALSAServerComponent;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.NetworkInfoUpdateComponent;
import com.winlator.xenvironment.components.PulseAudioComponent;
import com.winlator.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.xenvironment.components.VirGLRendererComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xenvironment.components.XServerComponent;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Property;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.Executors;

public class XServerDisplayActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    private XServerView xServerView;
    private InputControlsView inputControlsView;
    private TouchpadView touchpadView;
    private XEnvironment environment;
    private DrawerLayout drawerLayout;
    private Container container;
    private XServer xServer;
    private InputControlsManager inputControlsManager;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Runnable editInputControlsCallback;
    private Shortcut shortcut;
    private String[] graphicsDriver = {GraphicsDrivers.DEFAULT_VULKAN_DRIVER, GraphicsDrivers.DEFAULT_OPENGL_DRIVER};
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private ScreenInfo screenInfo = new ScreenInfo(Container.DEFAULT_SCREEN_SIZE);
    private KeyValueSet[] dxwrapperConfig;
    private KeyValueSet[] graphicsDriverConfig = {new KeyValueSet(), new KeyValueSet()};
    private KeyValueSet audioDriverConfig;
    private String wincomponents;
    private WineInfo wineInfo;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private ClipboardManager clipboardManager;
    private SharedPreferences preferences;
    private GalGamepad galPad;
    private boolean galPadEnabled;
    private String graphicsKey;
    private volatile boolean awaitingGameWindow;
    private volatile boolean mappedGame;
    private volatile int gameWindowId = -1;
    private volatile int windowGeneration;
    private volatile long lastFrameTime;
    private int checkGeneration;
    private volatile boolean gameDrew;
    private volatile boolean retriedProgram;
    private volatile int graphicsMode;
    private final WinHandler winHandler = new WinHandler(this);
    private float globalCursorSpeed = 1.0f;
    private boolean capturePointerOnExternalMouse = true;
    private MagnifierView magnifierView;
    private DebugDialog debugDialog;
    public int frameRatingWindowId = -1;
    private Win32AppWorkarounds win32AppWorkarounds;
    private String screenEffectProfile;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        setContentView(R.layout.xserver_display_activity);
        ForegroundService.startSession(this);

        final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        boolean useAndroidClipboardOnWine = preferences.getBoolean("use_android_clipboard_on_wine", false);
        clipboardManager = useAndroidClipboardOnWine ? (ClipboardManager)getSystemService(CLIPBOARD_SERVICE) : null;

        drawerLayout = findViewById(R.id.DrawerLayout);
        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> windowInsets.replaceSystemWindowInsets(0, 0, 0, 0));
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override public void onDrawerOpened(View view) {
                if (galPad != null) galPad.reset();
            }
        });

        View quickMenu = findViewById(R.id.pc_quick_menu);
        if (!isGenerateWineprefix()) {
            quickMenu.setVisibility(View.VISIBLE);
            quickMenu.setOnClickListener(view -> drawerLayout.openDrawer(GravityCompat.START));
        }

        NavigationView navigationView = findViewById(R.id.NavigationView);
        ProcessHelper.removeAllDebugCallbacks();
        boolean enableLogs = preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1;
        if (enableLogs) ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(this));
        Menu menu = navigationView.getMenu();
        menu.findItem(R.id.menu_item_logs).setVisible(enableLogs);
        navigationView.setNavigationItemSelectedListener(this);

        rootFS = RootFS.find(this);
        String game = getIntent().getStringExtra("exec_path");
        if (getIntent().hasExtra(GalAetherPcLocale.EXTRA_LOCALE) &&
                (game == null || !game.toLowerCase(java.util.Locale.ROOT).endsWith(".exe"))) {
            showStartupError(preloaderDialog, PcDiagnosis.PROGRAM, "没有收到启动程序", "请返回游戏库，重新选择启动程序。");
            return;
        }
        menu.findItem(R.id.menu_item_gal_graphics).setVisible(game != null);
        menu.findItem(R.id.menu_item_gal_pad).setVisible(game != null);
        if (game != null) {
            graphicsKey = "gal_graphics:" + game;
            // Library trials are temporary. Never write their choice into the container.
            int preferred = getIntent().getBooleanExtra("galaether_window", false) ? 1 : 0;
            int trial = getIntent().getIntExtra("gal_graphics_trial", -1);
            graphicsMode = trial >= 0 && trial <= 3 ? trial :
                    (getIntent().hasExtra("galaether_window") ? preferred :
                        preferences.getInt(graphicsKey, getIntent().getBooleanExtra("gal_prefer_compatibility", false) ? 1 : 0));
            if (graphicsMode < 0 || graphicsMode > 3) graphicsMode = 0;
            galPadEnabled = preferences.getBoolean("gal_pad:" + game, true);
        }

        if (!isGenerateWineprefix()) {
            ContainerManager containerManager = new ContainerManager(this);
            container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));
            // GalAether: a missing/invalid container_id used to crash here (NullPointerException); close cleanly instead.
            if (container == null) {
                android.widget.Toast.makeText(this, "找不到 PC 运行容器，请重试", android.widget.Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            containerManager.activateContainer(container);
            pcLocale = GalAetherPcLocale.normalize(getIntent().getStringExtra(GalAetherPcLocale.EXTRA_LOCALE));

            boolean wineprefixNeedsUpdate = container.getExtra("wineprefixNeedsUpdate").equals("t");
            if (wineprefixNeedsUpdate) {
                preloaderDialog.show(R.string.updating_system_files);
                WineUtils.updateWineprefix(this, (status) -> {
                    if (status == 0) {
                        container.putExtra("wineprefixNeedsUpdate", null);
                        container.putExtra("wincomponents", null);
                        container.saveData();
                        AppUtils.restartActivity(this);
                    }
                    else finish();
                });
                return;
            }

            win32AppWorkarounds = new Win32AppWorkarounds(this);

            String wineVersion = container.getWineVersion();
            wineInfo = WineInfo.fromIdentifier(this, wineVersion);

            if (wineInfo != WineInfo.MAIN_WINE_INFO) rootFS.setWinePath(wineInfo.path);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) shortcut = new Shortcut(container, new File(shortcutPath));

            String graphicsDriver = container.getGraphicsDriver();
            audioDriver = container.getAudioDriver();
            String dxwrapper = container.getDXWrapper();
            wincomponents = container.getWinComponents();
            String dxwrapperConfig = container.getDXWrapperConfig();
            String graphicsDriverConfig = container.getGraphicsDriverConfig();
            audioDriverConfig = new KeyValueSet(container.getAudioDriverConfig());
            screenInfo = resolveScreenInfo(container.getScreenSize());

            if (shortcut != null) {
                graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
                audioDriver = shortcut.getExtra("audioDriver", container.getAudioDriver());
                dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
                wincomponents = shortcut.getExtra("wincomponents", container.getWinComponents());
                dxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
                graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
                audioDriverConfig = new KeyValueSet(shortcut.getExtra("audioDriverConfig", container.getAudioDriverConfig()));
                screenInfo = resolveScreenInfo(shortcut.getExtra("screenSize", container.getScreenSize()));

                String dinputMapperType = shortcut.getExtra("dinputMapperType");
                if (!dinputMapperType.isEmpty()) winHandler.gamepadHandler.setDInputMapperType(Byte.parseByte(dinputMapperType));

                win32AppWorkarounds.applyStartupWorkarounds(!shortcut.wmClass.isEmpty() ? shortcut.wmClass : shortcut.path);
            }
            else {
                Intent intent = getIntent();
                if (intent.hasExtra("exec_path")) win32AppWorkarounds.applyStartupWorkarounds(FileUtils.getName(intent.getStringExtra("exec_path")));
            }

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);
            if (graphicsKey != null) {
                // Direct launches use Wine's built-in D3D. Keep the container and shortcuts intact.
                this.graphicsDriver[1] = graphicsMode == 2 ? GraphicsDrivers.ZINK :
                        graphicsMode == 3 ? GraphicsDrivers.GLADIO : GraphicsDrivers.VIRGL;
                this.graphicsDriverConfig[1] = new KeyValueSet();
                dxwrapper = DXWrappers.WINED3D;
                dxwrapperConfig = graphicsMode == 1 ? "csmt=0" : "";
            }
            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(dxwrapper, dxwrapperConfig);
        }

        preloaderDialog.show(R.string.starting_up);

        inputControlsManager = new InputControlsManager(this);
        xServer = new XServer(this, screenInfo);
        xServer.setWinHandler(winHandler);
        // Some engines draw into the Wine desktop instead of mapping a separate window.
        final boolean[] flags = {false, graphicsMode != 1 && (shortcut != null || getIntent().hasExtra("exec_path"))};
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (window.id == frameRatingWindowId) frameRating.update();
                if (mappedGame && window.isRenderable() && window.attributes.isViewable() &&
                        (window.id == gameWindowId || (window.getParent() != null && window.getParent().id == gameWindowId))) {
                    gameDrew = true;
                    lastFrameTime = android.os.SystemClock.elapsedRealtime();
                }
            }

            @Override
            public void onMapWindow(Window window) {
                if (awaitingGameWindow && window.isRenderable() && window.attributes.isViewable()) {
                    String app = PcDiagnosis.programName(window.getClassName());
                    if ("wfm.exe".equalsIgnoreCase(app)) {
                        // A failed WinHandler launch can open its own file manager. Only retry
                        // at startup, never when the user opens a folder during a game.
                        awaitingGameWindow = false;
                        retriedProgram = true;
                        if (!winHandler.startGameFile(game)) {
                            showStartupError(preloaderDialog, PcDiagnosis.PROGRAM, "无法打开游戏", "游戏路径过长，请移到更短的目录后重试。");
                        }
                    } else if (game != null && new File(game).getName().equalsIgnoreCase(app)) {
                        awaitingGameWindow = false;
                    }
                }
                if (game != null && window.isRenderable() && !window.isDesktopWindow() && window.attributes.isViewable()
                        && PcDiagnosis.isGameWindow(window.getClassName())) {
                    awaitingGameWindow = false;
                    if (gameWindowId < 0 || new File(game).getName().equalsIgnoreCase(PcDiagnosis.programName(window.getClassName()))) {
                        windowGeneration++;
                        gameWindowId = window.id;
                        lastFrameTime = 0;
                        gameDrew = false;
                    }
                    mappedGame = true;
                }
                if (!flags[0] && window.isRenderable() && !window.getClassName().isEmpty()) {
                    updateCursorVisibility();
                    preloaderDialog.closeOnUiThread();
                    flags[0] = true;
                }

                if (flags[1] && window.attributes.isViewable() && window.isDesktopWindow()) {
                    window.attributes.setViewable(false);
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                }

                if (win32AppWorkarounds != null) win32AppWorkarounds.applyWindowWorkarounds(window);
                changeFrameRatingVisibility(window, true);
            }

            @Override
            public void onUnmapWindow(Window window) {
                if (window.id == gameWindowId) {
                    windowGeneration++;
                    gameWindowId = -1;
                    gameDrew = false;
                    lastFrameTime = 0;
                }
                changeFrameRatingVisibility(window, false);
            }
        });

        setupUI();
        if (graphicsKey != null) {
            galPad = new GalGamepad(xServer);
            getSystemService(android.hardware.input.InputManager.class).registerInputDeviceListener(galPad, null);
        }

        Executors.newSingleThreadExecutor().execute(() -> {
            String[] gameArguments = null;
            if (!isGenerateWineprefix()) {
                setupWineSystemFiles();
                if (game != null && !game.toLowerCase(java.util.Locale.ROOT).endsWith(".lnk")) {
                    try {
                        gameArguments = WineUtils.gameArguments(new File(game),
                                new File(container.getRootDir(), ".wine/dosdevices"), container.drivesIterator(),
                                (graphicsMode == 1 ? "shell," : "nogui,") + screenInfo);
                    } catch (java.io.IOException | SecurityException e) {
                        showStartupError(preloaderDialog, PcDiagnosis.PROGRAM, "无法启动游戏", e instanceof java.io.IOException && e.getMessage() != null
                                ? e.getMessage() : "请检查游戏目录的读取权限。");
                        return;
                    }
                }
                if (!extractGraphicsDriverFiles()) {
                    showStartupError(preloaderDialog, PcDiagnosis.DRIVER, "图形驱动未能加载", "请检查可用空间并重新启动。若仍失败，请在设置中重新下载 PC 运行包。");
                    return;
                }
                changeWineAudioDriver();
            }
            // Both VirGL and Gladio share textures with the surface's EGL context.
            if (!xServerView.getRenderer().awaitSurface()) {
                showStartupError(preloaderDialog, PcDiagnosis.SURFACE, "游戏画面初始化超时", "请回到前台后重新启动游戏。");
                return;
            }
            if (!isFinishing() && !isDestroyed()) setupXEnvironment(gameArguments, preloaderDialog);
        });
    }

    private void showStartupError(PreloaderDialog preloaderDialog, int stage, String title, String message) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            preloaderDialog.closeOnUiThread();
            android.app.AlertDialog.Builder error = new android.app.AlertDialog.Builder(this)
                    .setTitle(title).setMessage(message)
                    .setCancelable(false)
                    .setPositiveButton("返回", (dialog, which) -> finish());
            if (getIntent().hasExtra("gal_library_path") && graphicsKey != null)
                error.setNeutralButton("换个方案", (d, w) -> exitToDoctor(-1, stage));
            error.show();
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (editInputControlsCallback != null) {
                editInputControlsCallback.run();
                editInputControlsCallback = null;
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus && galPad != null) galPad.reset();

        if (hasFocus) {
            if (capturePointerOnExternalMouse) {
                // Captured events are delivered to the focused view.
                View captureView = inputControlsView.getVisibility() == View.VISIBLE ? inputControlsView : touchpadView;
                if (captureView.requestFocus()) captureView.requestPointerCapture();
            }

            if (winHandler != null && clipboardManager != null && clipboardManager.hasPrimaryClip()) {
                ClipData primaryClip = clipboardManager.getPrimaryClip();
                if (primaryClip != null && primaryClip.getItemCount() > 0) {
                    winHandler.setClipboardData(primaryClip.getItemAt(0).getText().toString());
                }
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (environment != null) {
            xServerView.onResume();
            environment.onResume();
        }
        ForegroundService.onResumeSession(this);
    }

    @Override
    public void onPause() {
        checkGeneration++;
        if (galPad != null) galPad.reset();
        ForegroundService.onPauseSession(this);
        super.onPause();
        if (environment != null && !isInPictureInPictureMode()) {
            environment.onPause();
            xServerView.onPause();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        findViewById(R.id.pc_quick_menu).setVisibility(
                isInPictureInPictureMode || isGenerateWineprefix() ? View.GONE : View.VISIBLE);
        ForegroundService.setPipMode(isInPictureInPictureMode);
    }

    @Override
    protected void onDestroy() {
        checkGeneration++;
        if (galPad != null) {
            getSystemService(android.hardware.input.InputManager.class).unregisterInputDeviceListener(galPad);
            galPad.reset();
        }
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();
        ForegroundService.stopSession(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (environment != null) {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.openDrawer(GravityCompat.START);
            }
            else drawerLayout.closeDrawers();
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        final GLRenderer renderer = xServerView.getRenderer();
        final int menuItemId = item.getItemId();
        if (menuItemId == R.id.menu_item_keyboard) {
            AppUtils.showKeyboard(this);
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_input_controls) {
            showInputControlsDialog();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_toggle_fullscreen) {
            renderer.toggleFullscreen();
            if (touchpadView != null) { final TouchpadView tp = touchpadView; tp.postDelayed(tp::refreshXform, 150); }
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_force_fullscreen) {
            boolean on = !renderer.isForceWindowsFullscreen();
            renderer.setForceWindowsFullscreen(on);
            renderer.refreshScene();
            android.widget.Toast.makeText(this, on ? "已开启：居中放大游戏画面" : "已关闭：居中放大游戏画面", android.widget.Toast.LENGTH_SHORT).show();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_gal_graphics) {
            drawerLayout.closeDrawers();
            String[] choices = {"标准 · VirGL", "兼容窗口 · VirGL", "备用 · Zink", "原渲染 · Gladio"};
            new android.app.AlertDialog.Builder(this)
                .setTitle("黑屏修复 · 仅此游戏")
                .setSingleChoiceItems(choices, graphicsMode, (dialog, which) -> {
                    dialog.dismiss();
                    if (getIntent().hasExtra("gal_library_path")) {
                        new android.app.AlertDialog.Builder(this)
                            .setTitle("退出并试用" + choices[which] + "？")
                            .setMessage("请先存档。返回后点第一项试运行，确认正常后才会保存。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("退出并选择", (d, w) -> exitToDoctor(which, currentStage())).show();
                    } else {
                        preferences.edit().putInt(graphicsKey, which).apply();
                        android.widget.Toast.makeText(this, "已保存，重启游戏后生效", android.widget.Toast.LENGTH_LONG).show();
                    }
                }).setNeutralButton("游戏医生", (dialog, which) -> showDoctor(currentStage(), false))
                .setNegativeButton("取消", null).show();
        }
        else if (menuItemId == R.id.menu_item_gal_pad) {
            drawerLayout.closeDrawers();
            galPad.reset();
            new android.app.AlertDialog.Builder(this).setTitle("手柄 · " + (galPadEnabled ? "阅读模式" : "原生模式"))
                .setMessage("左摇杆移动鼠标，A 左键，B 右键\n十字键选项，Start 确认\nX 空格，Y Esc，LB 向上滚动，按住 RB 快进\n\n自定义控制配置优先。游戏自带手柄支持时可切回原生模式。")
                .setPositiveButton(galPadEnabled ? "切回原生" : "开启阅读模式", (dialog, which) -> {
                    galPadEnabled = !galPadEnabled;
                    preferences.edit().putBoolean("gal_pad:" + getIntent().getStringExtra("exec_path"), galPadEnabled).apply();
                }).setNegativeButton("关闭", null).show();
        }
        else if (menuItemId == R.id.menu_item_task_manager) {
            (new TaskManagerDialog(this)).show();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_active_windows) {
            (new ActiveWindowsDialog(this)).show();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_magnifier) {
            if (magnifierView == null) {
                final FrameLayout container = findViewById(R.id.FLXServerDisplay);
                magnifierView = new MagnifierView(this);
                magnifierView.setZoomButtonCallback((value) -> {
                    renderer.setMagnifierZoom(Mathf.clamp(renderer.getMagnifierZoom() + value, 1.0f, 3.0f));
                    magnifierView.setZoomValue(renderer.getMagnifierZoom());
                });
                magnifierView.setZoomValue(renderer.getMagnifierZoom());
                magnifierView.setHideButtonCallback(() -> {
                    container.removeView(magnifierView);
                    magnifierView = null;
                });
                container.addView(magnifierView);
            }
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_screen_effect) {
            (new ScreenEffectDialog(this)).show();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_pip_mode) {
            PictureInPictureParams pipParams = (new PictureInPictureParams.Builder())
                .setAspectRatio(screenInfo.aspectRatio())
                .build();
            enterPictureInPictureMode(pipParams);
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_logs) {
            debugDialog.show();
            drawerLayout.closeDrawers();
        }
        else if (menuItemId == R.id.menu_item_touchpad_help) {
            showTouchpadHelpDialog();
        }
        else if (menuItemId == R.id.menu_item_exit) {
            exit();
        }
        return true;
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    private final java.util.concurrent.atomic.AtomicBoolean exiting = new java.util.concurrent.atomic.AtomicBoolean();
    private int currentStage() {
        return PcDiagnosis.stage(gameWindowId >= 0, gameDrew, retriedProgram && !mappedGame, false);
    }

    private void showDoctor(int stage, boolean unavailable) {
        String exe = getIntent().getStringExtra("exec_path");
        String[] modes = {"标准 VirGL", "兼容窗口", "Zink", "Gladio"};
        String status = new File(exe).getName() + "  ·  " + modes[graphicsMode] + "\n\n" + PcDiagnosis.advice(stage);
        long updated = lastFrameTime;
        if (updated > 0) status += "\n最近一次窗口更新 · " + Math.max(0, (android.os.SystemClock.elapsedRealtime()-updated)/1000) + " 秒前";
        if (unavailable) status += "\n无法取得画面样本，未判断为黑屏。";
        boolean canSample = gameWindowId >= 0 && !unavailable && stage != PcDiagnosis.DARK && stage != PcDiagnosis.VISIBLE;
        if (canSample) status += "\n\n检测只在本机采样亮度，不保存或上传画面。";
        android.app.AlertDialog.Builder doctor = new android.app.AlertDialog.Builder(this)
                .setTitle("游戏医生").setMessage(status).setNegativeButton("返回游戏", null);
        if (canSample) doctor.setNeutralButton("检测画面", (d,w) -> checkPicture(++checkGeneration, windowGeneration, 0, true));
        else doctor.setNeutralButton("重绘画面", (d,w) -> {
            xServerView.getRenderer().refreshScene();
            android.widget.Toast.makeText(this, "已请求重新绘制，不会重启游戏", android.widget.Toast.LENGTH_SHORT).show();
        });
        if (getIntent().hasExtra("gal_library_path")) doctor.setPositiveButton("换个方案", (d,w) ->
            new android.app.AlertDialog.Builder(this).setTitle("退出并检查启动方案？")
                .setMessage("未保存的进度会丢失，请先存档。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出并检查", (dialog,which) -> exitToDoctor(-1,stage)).show());
        doctor.show();
    }

    private void checkPicture(int ticket, int generation, int count, boolean dark) {
        if (ticket != checkGeneration || isFinishing() || isDestroyed() || exiting.get()) return;
        if (generation != windowGeneration || gameWindowId < 0 ||
                (getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0 ||
                !xServerView.getHolder().getSurface().isValid()) {
            showDoctor(currentStage(), true);
            return;
        }
        Bitmap sample = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(xServerView, sample, status -> {
                try {
                    if (ticket != checkGeneration || isFinishing() || isDestroyed() || exiting.get()) return;
                    if (generation != windowGeneration || gameWindowId < 0 || status != PixelCopy.SUCCESS) {
                        showDoctor(currentStage(), true);
                        return;
                    }
                    int[] pixels = new int[32*18];
                    sample.getPixels(pixels, 0, 32, 0, 0, 32, 18);
                    boolean allDark = dark && PcDiagnosis.nearBlack(pixels);
                    if (count+1 < PcDiagnosis.SAMPLES) {
                        xServerView.postDelayed(() -> checkPicture(ticket, generation, count+1, allDark), 500);
                    } else {
                        showDoctor(allDark ? PcDiagnosis.DARK : PcDiagnosis.VISIBLE, false);
                    }
                } finally { sample.recycle(); }
            }, new android.os.Handler(android.os.Looper.getMainLooper()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            sample.recycle();
            showDoctor(currentStage(), true);
        }
    }

    private void exitToDoctor(int requested, int stage) {
        AppUtils.RestartApplicationOptions options = new AppUtils.RestartApplicationOptions();
        options.diagnoseGame = getIntent().getStringExtra("gal_library_path");
        options.graphicsStage = stage;
        options.failedGraphics = graphicsMode;
        options.preferredGraphics = requested;
        exit(options);
    }

    private void exit() { exit(null); }

    private void exit(AppUtils.RestartApplicationOptions options) {
        if (!exiting.compareAndSet(false, true)) return;
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();

        // Return to GalAether, never to Winlator's container file manager.
        ForegroundService.stopSession(this);
        String session = getIntent().getStringExtra("gal_pc_session");
        if (session != null) {
            if (options == null) options = new AppUtils.RestartApplicationOptions();
            options.pcSession = session;
            options.actualGraphics = graphicsMode;
        }
        AppUtils.restartApplication(this, options);
    }

    // GalAether: per-game PC language (default Japanese), see GalAetherPcLocale.
    private String pcLocale = GalAetherPcLocale.DEFAULT_LOCALE;

    private void setupWineSystemFiles() {
        String appVersion = String.valueOf(AppUtils.getVersionCode(this));
        String rfsVersion = String.valueOf(rootFS.getVersion());
        boolean containerDataChanged = false;

        boolean wineprefixWasUpdated = WineUtils.isWineprefixWasUpdated(container);
        if (!container.getExtra("appVersion").equals(appVersion) || !container.getExtra("rfsVersion").equals(rfsVersion) || wineprefixWasUpdated) {
            applyGeneralPatches(container);
            container.putExtra("appVersion", appVersion);
            container.putExtra("rfsVersion", rfsVersion);
            containerDataChanged = true;
        }

        if (verifyUserRegistry()) containerDataChanged = true;
        if (extractDXWrapperFiles()) containerDataChanged = true;

        // GalAether: CJK locale + fonts so Japanese/Chinese games do not show garbled text or boxes.
        File galRootDir = rootFS.getRootDir();
        GalAetherPcLocale.ensureLocalePack(this, galRootDir);
        if (GalAetherPcLocale.ensureCjkFonts(galRootDir)) containerDataChanged = true;
        GalAetherPcLocale.applyPerLaunch(galRootDir, pcLocale);
        applyGalAetherDllOverrides();

        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        String desktopTheme = container.getDesktopTheme();
        if (!(desktopTheme+","+xServer.screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), xServer.screenInfo);
            container.putExtra("desktopTheme", desktopTheme+","+xServer.screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(this, container);
        WineUtils.createDosdevicesSymlinks(container, true);

        String startupSelection = String.valueOf(container.getStartupSelection());
        if (!startupSelection.equals(container.getExtra("startupSelection")) || wineprefixWasUpdated) {
            WineUtils.changeServicesStatus(container, container.getStartupSelection());
            container.putExtra("startupSelection", startupSelection);
            containerDataChanged = true;
        }

        boolean openAndroidBrowserFromWine = preferences.getBoolean("open_android_browser_from_wine", true);
        String openAndroidBrowserFromWineStr = openAndroidBrowserFromWine ? "t" : "f";
        if (!openAndroidBrowserFromWineStr.equals(container.getExtra("openAndroidBrowserFromWine")) || wineprefixWasUpdated) {
            WineUtils.changeBrowsersRegistryKey(container, openAndroidBrowserFromWine);
            container.putExtra("openAndroidBrowserFromWine", openAndroidBrowserFromWineStr);
            containerDataChanged = true;
        }

        if (containerDataChanged) container.saveData();
    }

    private void setupXEnvironment(String[] gameArguments, PreloaderDialog preloaderDialog) {
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsFragment.DEFAULT_WINE_DEBUG_CHANNELS);
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty() ? "+"+wineDebugChannels.replace(",", ",+") : "-all");

        FileUtils.clear(rootFS.getTmpDir());

        GuestProgramLauncherComponent guestProgramLauncherComponent = new GuestProgramLauncherComponent();

        if (container != null) {
            if (container.getHUDMode() == FrameRating.Mode.FULL.ordinal()) envVars.put("X11_WND_GPU_INFO", "1");

            if (gameArguments != null) {
                guestProgramLauncherComponent.setGameArguments(gameArguments);
                awaitingGameWindow = true;
            } else {
                String desktopName = shortcut != null || getIntent().hasExtra("exec_path") ? "nogui" : "shell";
                String guestExecutable = "wine explorer /desktop="+desktopName+","+xServer.screenInfo+" "+getWineStartCommand();
                guestProgramLauncherComponent.setGuestExecutable(guestExecutable);
            }

            envVars.putAll(container.getEnvVars());
            if (graphicsMode == 1) {
                envVars.put("mesa_glthread", "false");
                envVars.remove("VIRGL_NO_READBACK");
                envVars.remove("MESA_NO_ERROR");
            }
            if (shortcut != null) envVars.putAll(shortcut.getExtra("envVars"));
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");

            guestProgramLauncherComponent.setBox64Preset(shortcut != null ? shortcut.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset());
        }

        environment = new XEnvironment(this, rootFS);
        environment.addComponent(new SysVSharedMemoryComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        environment.addComponent(new XServerComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.XSERVER_PATH)));
        environment.addComponent(new NetworkInfoUpdateComponent());

        if (audioDriver.equals(AudioDrivers.ALSA)) {
            envVars.put("ANDROID_ALSA_SERVER", rootPath+UnixSocketConfig.ALSA_SERVER_PATH);
            envVars.put("ANDROID_ASERVER_USE_SHM", ALSAClient.USE_SHARED_MEMORY ? "true" : "false");

            ALSAClient.Options options = ALSAClient.Options.fromKeyValueSet(audioDriverConfig);
            environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.ALSA_SERVER_PATH), options));
        }
        else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
            PulseAudioComponent pulseAudioComponent = new PulseAudioComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.PULSE_SERVER_PATH));
            envVars.put("PULSE_SERVER", rootPath+UnixSocketConfig.PULSE_SERVER_PATH);

            if (!audioDriverConfig.isEmpty()) {
                envVars.put("PULSE_LATENCY_MSEC", audioDriverConfig.getInt("latencyMillis", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS));
                pulseAudioComponent.setVolume(audioDriverConfig.getFloat("volume", AudioDriverConfigDialog.DEFAULT_VOLUME));
                pulseAudioComponent.setPerformanceMode(audioDriverConfig.getInt("performanceMode", AudioDriverConfigDialog.DEFAULT_PERFORMANCE_MODE));
            }
            else envVars.put("PULSE_LATENCY_MSEC", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS);
            environment.addComponent(pulseAudioComponent);
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) {
            VortekRendererComponent.Options options = VortekRendererComponent.Options.fromKeyValueSet(this, graphicsDriverConfig[0]);
            VortekRendererComponent vortekRendererComponent = new VortekRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VORTEK_SERVER_PATH), options);
            environment.addComponent(vortekRendererComponent);
        }
        if (graphicsDriver[1].equals(GraphicsDrivers.VIRGL)) {
            environment.addComponent(new VirGLRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VIRGL_SERVER_PATH)));
        }

        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback(status -> {
            if (gameArguments != null && !mappedGame && getIntent().hasExtra("gal_library_path")) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && !exiting.get())
                        exitToDoctor(-1, PcDiagnosis.stage(mappedGame, gameDrew, retriedProgram, true));
                });
            } else exit();
        });
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = getIntent().getParcelableExtra("wine_info");
            if (wineInfo != null) WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (!isGenerateWineprefix()) GalAetherPcLocale.putEnvVars(envVars, rootFS.getRootDir(), pcLocale);
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        winHandler.start();
        environment.startEnvironmentComponents();
        if (gameArguments != null) {
            xServerView.postDelayed(() -> {
                awaitingGameWindow = false;
                if (isFinishing() || isDestroyed() || exiting.get() || mappedGame || !preloaderDialog.isShowing()) return;
                // Stop blocking input after a slow boot. Wine keeps running until the player exits.
                preloaderDialog.close();
                android.widget.Toast.makeText(this, "仍在等待游戏窗口。可点右下角菜单 → 黑屏修复 → 游戏医生",
                        android.widget.Toast.LENGTH_LONG).show();
            }, 30000);
        }
        envVars.clear();
        graphicsDriver = null;
        dxwrapperConfig = null;
        graphicsDriverConfig = null;
        audioDriver = null;
        audioDriverConfig = null;
        wincomponents = null;
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        xServerView = new XServerView(this, xServer);
        final GLRenderer renderer = xServerView.getRenderer();
        renderer.setCursorVisible(false);
        renderer.setCursorColor(preferences.getInt("cursor_color", 0xffffff));
        renderer.setCursorScale(preferences.getFloat("cursor_scale", 1.0f));
        // GalAether：启动时可通过 galaether_force_fullscreen 默认开启「居中放大游戏画面」
        boolean galForceFullscreen = graphicsMode != 1 && getIntent() != null && getIntent().getBooleanExtra("galaether_force_fullscreen", false);
        renderer.setForceWindowsFullscreen((shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1")) || galForceFullscreen);

        xServer.setRenderer(renderer);
        rootView.addView(xServerView);

        globalCursorSpeed = preferences.getFloat("cursor_speed", 1.0f);
        capturePointerOnExternalMouse = preferences.getBoolean("capture_pointer_on_external_mouse", true);
        touchpadView = new TouchpadView(this, xServer, capturePointerOnExternalMouse);
        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setMoveCursorToTouchpoint(preferences.getBoolean("move_cursor_to_touchpoint", false));
        touchpadView.setFourFingersTapCallback(() -> {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) drawerLayout.openDrawer(GravityCompat.START);
        });
        rootView.addView(touchpadView);

        inputControlsView = new InputControlsView(this);
        inputControlsView.setOverlayOpacity(preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
        inputControlsView.setTouchpadView(touchpadView);
        if (capturePointerOnExternalMouse) {
            inputControlsView.setOnCapturedPointerListener((view, event) ->
                touchpadView.isEnabled() && touchpadView.onCapturedPointer(view, event));
        }
        inputControlsView.setXServer(xServer);
        inputControlsView.setVisibility(View.GONE);
        rootView.addView(inputControlsView);

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (shortcut != null) {
            String controlsProfile = shortcut.getExtra("controlsProfile");
            if (!controlsProfile.isEmpty()) {
                ControlsProfile profile = inputControlsManager.getProfile(Integer.parseInt(controlsProfile));
                if (profile != null) showInputControls(profile);
            }
        }

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
        AppUtils.observeSoftKeyboardVisibility(drawerLayout, renderer::setScreenOffsetYRelativeToCursor);
    }

    private void showInputControlsDialog() {
        final ContentDialog dialog = new ContentDialog(this, R.layout.input_controls_dialog);
        dialog.setTitle(R.string.input_controls);
        dialog.setIcon(R.drawable.icon_input_controls);

        final Spinner sProfile = dialog.findViewById(R.id.SProfile);
        Runnable loadProfileSpinner = () -> {
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            ArrayList<String> profileItems = new ArrayList<>();
            int selectedPosition = 0;
            profileItems.add("-- "+getString(R.string.disabled)+" --");
            for (int i = 0; i < profiles.size(); i++) {
                ControlsProfile profile = profiles.get(i);
                if (profile == inputControlsView.getProfile()) selectedPosition = i + 1;
                profileItems.add(profile.getName());
            }

            sProfile.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, profileItems));
            sProfile.setSelection(selectedPosition);
        };
        loadProfileSpinner.run();

        final CheckBox cbRelativeMouseMovement = dialog.findViewById(R.id.CBRelativeMouseMovement);
        cbRelativeMouseMovement.setChecked(xServer.isRelativeMouseMovement());

        final CheckBox cbShowTouchscreenControls = dialog.findViewById(R.id.CBShowTouchscreenControls);
        cbShowTouchscreenControls.setChecked(inputControlsView.isShowTouchscreenControls());

        dialog.findViewById(R.id.BTSettings).setOnClickListener((v) -> {
            int position = sProfile.getSelectedItemPosition();
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("edit_input_controls", true);
            intent.putExtra("selected_profile_id", position > 0 ? inputControlsManager.getProfiles().get(position - 1).id : 0);
            editInputControlsCallback = () -> {
                hideInputControls();
                inputControlsManager.loadProfiles(true);
                loadProfileSpinner.run();
            };
            startActivityForResult(intent, MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE);
        });

        dialog.setOnConfirmCallback(() -> {
            xServer.setRelativeMouseMovement(cbRelativeMouseMovement.isChecked());
            inputControlsView.setShowTouchscreenControls(cbShowTouchscreenControls.isChecked());
            int position = sProfile.getSelectedItemPosition();
            if (position > 0) {
                showInputControls(inputControlsManager.getProfiles().get(position - 1));
            }
            else hideInputControls();
        });

        dialog.show();
    }

    private void showInputControls(ControlsProfile profile) {
        inputControlsView.setVisibility(View.VISIBLE);
        inputControlsView.requestFocus();
        inputControlsView.setProfile(profile);

        touchpadView.setSensitivity(profile.getCursorSpeed() * globalCursorSpeed);
        touchpadView.setPointerButtonRightEnabled(false);

        touchpadView.setEnabled(!profile.isDisableMouseInput());
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void hideInputControls() {
        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.GONE);
        inputControlsView.setProfile(null);

        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setPointerButtonLeftEnabled(true);
        touchpadView.setPointerButtonRightEnabled(true);

        touchpadView.setEnabled(true);
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void updateCursorVisibility() {
        ControlsProfile profile = inputControlsView.getProfile();
        xServerView.getRenderer().setCursorVisible(profile == null || profile.isCursorVisible());
    }

    private boolean extractGraphicsDriverFiles() {
        envVars.put("vblank_mode", "0");

        String cacheId = "";
        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            cacheId += graphicsDriver[0]+"-"+graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
        }
        else cacheId += graphicsDriver[0]+"-"+DefaultVersion.valueOf(graphicsDriver[0]);
        cacheId += "-"+graphicsDriver[1]+"-"+DefaultVersion.valueOf(graphicsDriver[1]);

        String currentGraphicsDriver = preferences.getString("current_graphics_driver", "");
        boolean changed = !cacheId.equals(currentGraphicsDriver);
        File rootDir = rootFS.getRootDir();
        File libDir = rootFS.getLibDir();

        File libGL = new File(libDir, "libGL.so.1");
        changed |= !libGL.isFile() || libGL.length() == 0;
        boolean installed = true;
        if (changed) {
            FileUtils.delete(new File(libDir, "libvulkan_freedreno.so"));
            FileUtils.delete(new File(libDir, "libvulkan_vortek.so"));
            FileUtils.delete(new File(libDir, "libGL.so.1.7.0"));

            File vulkanICDDir = new File(rootDir, "/usr/share/vulkan/icd.d");
            FileUtils.delete(vulkanICDDir);
            vulkanICDDir.mkdirs();

            // Mark the driver ready only after extraction. Interrupted installs must be retried.
            preferences.edit().remove("current_graphics_driver").apply();
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            TurnipConfigDialog.setEnvVars(this, graphicsDriverConfig[0], envVars);

            if (changed) {
                String version = graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
                GeneralComponents.extractFile(GeneralComponents.Type.TURNIP, this, version, DefaultVersion.TURNIP);
            }
        }
        else if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && (changed || MainActivity.DEBUG_MODE)) {
            installed &= TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", rootDir);
        }

        switch (graphicsDriver[1]) {
            case GraphicsDrivers.ZINK:
                envVars.put("GALLIUM_DRIVER", "zink");
                envVars.put("ZINK_CONTEXT_THREADED", "1");
                if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) envVars.put("MESA_GL_VERSION_OVERRIDE", "3.3");

                if (changed) installed &= TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/zink-"+DefaultVersion.ZINK+".tzst", rootDir);
                break;
            case GraphicsDrivers.VIRGL:
                envVars.put("GALLIUM_DRIVER", "virpipe");
                // Legacy visual novels copy rendered frames back for fades and CPU composition.
                if (graphicsMode == 1) envVars.remove("VIRGL_NO_READBACK");
                else envVars.put("VIRGL_NO_READBACK", "true");
                envVars.put("VIRGL_SERVER_PATH", rootDir+UnixSocketConfig.VIRGL_SERVER_PATH);
                VirGLConfigDialog.setEnvVars(graphicsDriverConfig[1], envVars);

                if (changed) installed &= TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/virgl-"+DefaultVersion.VIRGL+".tzst", rootDir);
                break;
            case GraphicsDrivers.GLADIO:
                envVars.put("GLADIO_NO_ERROR", "1");

                if (changed || MainActivity.DEBUG_MODE) installed &= TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/gladio-"+DefaultVersion.GLADIO+".tzst", rootDir);
                break;
        }
        // All three driver archives only contain the versioned file. The loader link
        // belongs to rootfs and can be missing after an interrupted first installation.
        if (installed && !libGL.isFile() && new File(libDir, "libGL.so.1.7.0").length() > 0) {
            FileUtils.symlink("libGL.so.1.7.0", libGL.getAbsolutePath());
        }
        installed &= libGL.isFile() && libGL.length() > 0;
        if (!installed && graphicsMode == 0 && graphicsKey != null &&
                GraphicsDrivers.VIRGL.equals(graphicsDriver[1])) {
            // Retry exactly once without leaking Mesa's virpipe settings into Gladio.
            graphicsMode = 3;
            graphicsDriver[1] = GraphicsDrivers.GLADIO;
            graphicsDriverConfig[1] = new KeyValueSet();
            envVars.remove("GALLIUM_DRIVER");
            envVars.remove("VIRGL_NO_READBACK");
            envVars.remove("VIRGL_SERVER_PATH");
            envVars.remove("MESA_EXTENSION_OVERRIDE");
            envVars.remove("MESA_GL_VERSION_OVERRIDE");
            return extractGraphicsDriverFiles();
        }
        if (changed && installed) {
            preferences.edit().putString("current_graphics_driver", cacheId).apply();
        }
        return installed;
    }

    private void showTouchpadHelpDialog() {
        ContentDialog dialog = new ContentDialog(this, R.layout.touchpad_help_dialog);
        dialog.setTitle(R.string.touchpad_help);
        dialog.setIcon(R.drawable.icon_help);
        dialog.findViewById(R.id.BTCancel).setVisibility(View.GONE);
        dialog.show();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (touchpadView == null || drawerLayout.isDrawerOpen(GravityCompat.START)) return super.dispatchGenericMotionEvent(event);
        if (useGalPad(event.getDevice()) && galPad.move(event)) return true;
        return winHandler.onGenericMotionEvent(event) || touchpadView.onExternalMouseEvent(event) || super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (inputControlsView == null || drawerLayout.isDrawerOpen(GravityCompat.START)) return super.dispatchKeyEvent(event);
        if (useGalPad(event.getDevice()) && galPad.handle(event)) return true;
        return inputControlsView.onKeyEvent(event) || winHandler.onKeyEvent(event) || xServer.keyboard.onKeyEvent(event) ||
               (!ExternalController.isGameController(event.getDevice()) && super.dispatchKeyEvent(event));
    }

    private boolean useGalPad(android.view.InputDevice device) {
        return galPad != null && galPadEnabled && ExternalController.isGameController(device)
            && inputControlsView.getProfile() == null && hasWindowFocus();
    }

    public InputControlsView getInputControlsView() {
        return inputControlsView;
    }

    // GalAether: WineD3D black-screen fix. With the bundled (main) WineD3D the d3d/ddraw
    // DLLs must load as builtin; stale native copies left by another wrapper can give a
    // black window. Other wrappers (DXVK, cnc-ddraw, d7vk) keep native,builtin.
    private void applyGalAetherDllOverrides() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        if (!userRegFile.isFile()) return;
        boolean useBuiltin = DXWrappers.WINED3D.equals(dxwrapper)
            && WineInfo.MAIN_WINE_VERSION.equals(dxwrapperConfig[0].get("version", DefaultVersion.WINED3D));
        String ddrawWrapper = dxwrapperConfig[0].get("ddrawWrapper", DXWrappers.WINED3D);
        final String key = "Software\\Wine\\DllOverrides";
        final String[] libs = {"d3d8", "d3d9", "d3d10", "d3d10_1", "d3d10core", "d3d11", "dxgi", "wined3d"};
        String mode = useBuiltin ? "builtin" : "native,builtin";
        boolean ddrawBuiltin = useBuiltin && DXWrappers.WINED3D.equals(ddrawWrapper);
        try (WineRegistryEditor r = new WineRegistryEditor(userRegFile)) {
            r.setCreateKeyIfNotExist(true);
            for (String name : libs) r.setStringValue(key, name, mode);
            r.setStringValue(key, "ddraw", ddrawBuiltin ? "builtin" : "native,builtin");
        }
        catch (Exception ignored) {}
    }

    private boolean extractDXWrapperFiles() {
        String cacheId = "";
        if (dxwrapper.equals(DXWrappers.DXVK)) {
            DXVKConfigDialog.setEnvVars(this, dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0]));
        }
        else if (dxwrapper.equals(DXWrappers.WINED3D)) {
            WineD3DConfigDialog.setEnvVars(dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
        }

        String ddrawWrapper = dxwrapperConfig[0].get("ddrawWrapper", DXWrappers.WINED3D);
        cacheId += "-"+DXWrappers.VKD3D+"-"+dxwrapperConfig[1].get("version", DefaultVersion.VKD3D)+"-"+ddrawWrapper;
        boolean changed = !cacheId.equals(container.getExtra("dxwrapper"));
        VKD3DConfigDialog.setEnvVars(dxwrapperConfig[1], envVars);

        if (ddrawWrapper.equals(DXWrappers.CNC_DDRAW)) envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\ProgramData\\cnc-ddraw\\ddraw.ini");

        if (!changed) return false;
        container.putExtra("dxwrapper", cacheId);

        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");

        if (dxwrapper.equals(DXWrappers.WINED3D)) {
            String version = dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
            if (version.equals(WineInfo.MAIN_WINE_VERSION)) {
                final String[] dlls = {"d3d8.dll", "d3d9.dll", "d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll", "d3d12core.dll", "dxgi.dll", "ddraw.dll", "wined3d.dll"};
                restoreBuiltinDllFiles(dlls);
            }
            else GeneralComponents.extractFile(GeneralComponents.Type.WINED3D, this, version, DefaultVersion.WINED3D);
        }
        else if (dxwrapper.equals(DXWrappers.DXVK)) {
            final boolean[] hasD3D8DllFile = {false};
            final boolean[] hasD3D10DllFile = {false};

            GeneralComponents.extractFile(GeneralComponents.Type.DXVK, this, dxwrapperConfig[0].get("version"), DefaultVersion.DXVK(graphicsDriver[0]), (destination, size) -> {
                String name = destination.getName();
                if (name.equals("d3d10.dll")) {
                    hasD3D10DllFile[0] = true;
                }
                else if (name.equals("d3d8.dll")) {
                    hasD3D8DllFile[0] = true;
                }
                return destination;
            });

            if (!hasD3D8DllFile[0]) {
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d8vk-"+DefaultVersion.D8VK+".tzst", windowsDir);
            }
            if (!hasD3D10DllFile[0]) restoreBuiltinDllFiles("d3d10.dll", "d3d10_1.dll");
        }

        GeneralComponents.extractFile(GeneralComponents.Type.VKD3D, this, dxwrapperConfig[1].get("version"), DefaultVersion.VKD3D);

        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");
        FileUtils.delete(new File(containerSysWoW64Dir, "ddraw_.dll"));

        switch (ddrawWrapper) {
            case DXWrappers.CNC_DDRAW:
                final String assetDir = "dxwrapper/cnc-ddraw-"+DefaultVersion.CNC_DDRAW;
                File configFile = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/ddraw.ini");
                if (!configFile.isFile()) FileUtils.copy(this, assetDir+"/ddraw.ini", configFile);
                File shadersDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/Shaders");
                FileUtils.delete(shadersDir);
                FileUtils.copy(this, assetDir+"/Shaders", shadersDir);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, assetDir+"/ddraw.tzst", windowsDir);
                break;
            case DXWrappers.D7VK:
                restoreBuiltinDllFiles("ddraw.dll");
                (new File(containerSysWoW64Dir, "ddraw.dll")).renameTo(new File(containerSysWoW64Dir, "ddraw_.dll"));
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d7vk-"+DefaultVersion.D7VK+".tzst", windowsDir);
                break;
            default:
                restoreBuiltinDllFiles("ddraw.dll");
                break;
        }
        return true;
    }

    private void extractWinComponentFiles() {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");

        // GalAether: wincomponents are not shipped in the runtime pack; skip when the index is missing.
        String wincomponentsJSON = FileUtils.readString(this, "wincomponents/wincomponents.json");
        if (wincomponentsJSON == null) return;

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(wincomponentsJSON);
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1])) continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
                }
                else {
                    JSONObject wincomponentJSONObject = wincomponentsJSONObject.getJSONObject(identifier);
                    if (wincomponentJSONObject.getBoolean("restoreBuiltinDlls")) {
                        JSONArray dlnames = wincomponentJSONObject.getJSONArray("dlnames");
                        for (int i = 0; i < dlnames.length(); i++) {
                            String dlname = dlnames.getString(i);
                            builtinDlls.add(!dlname.endsWith(".exe") ? dlname+".dll" : dlname);
                        }
                    }
                    else {
                        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir, (destination, size) -> {
                            String name = destination.getName();
                            if (name.endsWith(".dll") || name.endsWith(".manifest") || name.endsWith("_deadbeef")) FileUtils.delete(destination);
                            return null;
                        });
                    }
                }

                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative);
            }

            if (!builtinDlls.isEmpty()) restoreBuiltinDllFiles(builtinDlls.toArray(new String[0]));
            WineUtils.overrideWinComponentDlls(this, container, wincomponents);
        }
        catch (JSONException e) {}
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, rootFS.getWinePath());
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");;

        for (String dll : dlls) {
            FileUtils.copy(new File(wineSysWoW64Dir, dll), new File(containerSysWoW64Dir, dll));
            FileUtils.copy(new File(wineSystem32Dir, dll), new File(containerSystem32Dir, dll));
        }
    }

    private boolean isGenerateWineprefix() {
        return getIntent().getBooleanExtra("generate_wineprefix", false);
    }

    private String getWineStartCommand() {
        String cmdArgs = "";
        String execPath = null;
        String execArgs = "";

        if (shortcut != null) {
            execArgs = shortcut.getExtra("execArgs");
            execArgs = !execArgs.isEmpty() ? " "+execArgs : "";

            if (shortcut.isLinkPath()) {
                cmdArgs = "\""+shortcut.path+"\""+execArgs;
            }
            else execPath = shortcut.path;
        }
        else {
            Intent intent = getIntent();
            if (intent.hasExtra("exec_path")) {
                execPath = WineUtils.unixToDOSPath(intent.getStringExtra("exec_path"), container);

                if (execPath.endsWith(".lnk")) {
                    cmdArgs = "\""+execPath+"\"";
                    execPath = null;
                }
            }
        }

        if (execPath != null) {
            String execDir = FileUtils.getDirname(execPath);
            // G: is the drive's last working directory, while G:\ is the mounted game root.
            if (execDir.length() == 2 && execDir.charAt(1) == ':') execDir += "\\";
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
            }
            cmdArgs = "/dir "+StringUtils.escapeDOSPath(execDir)+" \""+filename+"\""+execArgs;
        }

        if (cmdArgs.isEmpty()) cmdArgs = "/dir C:\\windows \"wfm.exe\"";

        if (overrideEnvVars != null && overrideEnvVars.has("EXTRA_EXEC_ARGS")) {
            cmdArgs += " "+overrideEnvVars.get("EXTRA_EXEC_ARGS");
            overrideEnvVars.remove("EXTRA_EXEC_ARGS");
        }
        return "C:\\windows\\winhandler.exe "+cmdArgs;
    }

    public XServer getXServer() {
        return xServer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerView getXServerView() {
        return xServerView;
    }

    public Container getContainer() {
        return container;
    }

    public RootFS getRootFs() {
        return rootFS;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public String getDXWrapper() {
        return dxwrapper;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public void setScreenInfo(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
    }

    private ScreenInfo resolveScreenInfo(String value) {
        if (!value.equals("native")) return new ScreenInfo(value);

        int width = AppUtils.getScreenWidth();
        int height = AppUtils.getScreenHeight();
        return new ScreenInfo(width - (width % 2), height - (height % 2));
    }

    public String getWinComponents() {
        return wincomponents;
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public DebugDialog getDebugDialog() {
        return debugDialog;
    }

    public String getScreenEffectProfile() {
        return screenEffectProfile;
    }

    public void setScreenEffectProfile(String screenEffectProfile) {
        this.screenEffectProfile = screenEffectProfile;
    }

    private void changeWineAudioDriver() {
        if (!audioDriver.equals(container.getExtra("audioDriver"))) {
            File rootDir = rootFS.getRootDir();
            File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                if (audioDriver.equals(AudioDrivers.ALSA)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "alsa");
                }
                else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "pulse");
                }
            }
            container.putExtra("audioDriver", audioDriver);
            container.saveData();
        }
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = rootFS.getRootDir();
        FileUtils.delete(new File(rootDir, "/opt/apps"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "rootfs_patches.tzst", rootDir);
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "pulseaudio.tzst", new File(getFilesDir(), "pulseaudio"));
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("dxwrapper", null);
        container.putExtra("desktopTheme", null);
        SettingsFragment.resetPreferenceVersions(this);
    }

    public void changeFrameRatingVisibility(Window window, boolean visible) {
        if (frameRating == null) return;
        if (visible) {
            if (window.id == frameRatingWindowId) return;
            Window child = window.getChildAt(0);
            boolean viewable = window.attributes.isMapped() && window.getWidth() >= ScreenInfo.MIN_WIDTH && window.getHeight() >= ScreenInfo.MIN_HEIGHT;
            Window frameRatingWindow = null;
            if (viewable && (window.isSurface() || (child != null && child.isSurface()))) {
                frameRatingWindow = window.isSurface() ? window : child;
            }
            else if (window.isSurface() && !window.isApplicationWindow()) {
                Window parent = window.getParent();
                if (parent != null && parent.isApplicationWindow() && !parent.isSurface()) frameRatingWindow = window;
            }

            if (frameRatingWindow != null) {
                if (frameRating.getMode() == FrameRating.Mode.FULL) {
                    Property gpuInfo = frameRatingWindow.getProperty(Atom._NET_WM_GPU_INFO);
                    frameRating.setGPUInfo(gpuInfo != null ? new String(gpuInfo.data.array()) : "N/A");
                }
                frameRatingWindowId = frameRatingWindow.id;
                frameRating.reset();
            }
        }
        else if (window.id == frameRatingWindowId) {
            frameRatingWindowId = -1;
            runOnUiThread(() -> frameRating.setVisibility(View.GONE));
        }
    }

    public boolean verifyUserRegistry() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        String lastModified = String.valueOf(userRegFile.lastModified());

        if (!lastModified.equals(container.getExtra("userRegLastModified"))) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                registryEditor.removeKey("Software\\Wow6432Node\\Wine", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
