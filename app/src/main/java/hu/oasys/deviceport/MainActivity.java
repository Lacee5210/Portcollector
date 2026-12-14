package hu.oasys.deviceport;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** OASYS-styled Android hardware diagnostics and live telemetry dashboard. */
public final class MainActivity extends Activity {
    private static final int REQUEST_DIRECTORY = 4107;
    private static final int BG = Color.rgb(7, 9, 13);
    private static final int PANEL = Color.rgb(17, 21, 28);
    private static final int PANEL_ALT = Color.rgb(23, 28, 37);
    private static final int ORANGE = Color.rgb(255, 136, 18);
    private static final int ORANGE_SOFT = Color.rgb(255, 177, 82);
    private static final int BLUE = Color.rgb(65, 185, 255);
    private static final int GREEN = Color.rgb(85, 220, 150);
    private static final int TEXT = Color.rgb(239, 242, 247);
    private static final int MUTED = Color.rgb(143, 154, 171);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, TextView> liveValues = new LinkedHashMap<>();
    private final Map<String, SparklineView> liveGraphs = new LinkedHashMap<>();
    private Uri treeUri;
    private LinearLayout page;
    private TextView exportStatus;
    private Button collectButton;
    private CheckBox rootCheck;
    private TextView rootStatusView;
    private TextView rootDriverView;
    private TextView rootBootView;
    private TextView rootTreeView;
    private TextView rootTreeModelView;
    private TextView rootTreeCompatibleView;
    private final Map<String, String> rootLiveOverrides = new LinkedHashMap<>();
    private volatile boolean rootGranted;
    private volatile boolean rootProbeRunning;
    private volatile boolean rootInventoryRunning;
    private volatile boolean rootMetricsRunning;
    private volatile boolean rootBootRunning;
    private volatile boolean rootTreeRunning;
    private volatile String rootStatusMessage = "Az alkalmazás indulásakor automatikus ellenőrzés fut.";
    private String currentScreen = "home";
    private DeviceMetrics latestMetrics;
    private long lastRx = -1;
    private long lastTx = -1;
    private long lastSampleAt = -1;

    private final Runnable telemetryLoop = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            refreshTelemetry();
            handler.postDelayed(this, 1200);
        }
    };

    private final Runnable rootDriverLoop = new Runnable() {
        @Override public void run() {
            if (isFinishing() || !"drivers".equals(currentScreen)) return;
            loadRootDriverInventory();
            handler.postDelayed(this, 8000);
        }
    };

    private final Runnable rootMetricsLoop = new Runnable() {
        @Override public void run() {
            if (isFinishing() || !"monitor".equals(currentScreen) || !rootGranted) return;
            loadRootLiveMetrics();
            handler.postDelayed(this, 8000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        showHome();
        checkRootAtStartup();
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(telemetryLoop);
        handler.post(telemetryLoop);
        if ("drivers".equals(currentScreen)) handler.post(rootDriverLoop);
        if ("monitor".equals(currentScreen) && rootGranted) handler.post(rootMetricsLoop);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(telemetryLoop);
        handler.removeCallbacks(rootDriverLoop);
        handler.removeCallbacks(rootMetricsLoop);
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(telemetryLoop);
        executor.shutdown();
        super.onDestroy();
    }

    private void refreshTelemetry() {
        DeviceMetrics metrics = DeviceMetrics.sample(this);
        latestMetrics = metrics;
        long now = System.currentTimeMillis();
        long rxRate = 0;
        long txRate = 0;
        if (lastSampleAt > 0 && now > lastSampleAt) {
            double seconds = (now - lastSampleAt) / 1000.0;
            if (metrics.networkRxBytes >= lastRx && lastRx >= 0) rxRate = (long) ((metrics.networkRxBytes - lastRx) / seconds);
            if (metrics.networkTxBytes >= lastTx && lastTx >= 0) txRate = (long) ((metrics.networkTxBytes - lastTx) / seconds);
        }
        lastRx = metrics.networkRxBytes;
        lastTx = metrics.networkTxBytes;
        lastSampleAt = now;

        putValue("cpu", metrics.cpuPercent + "%");
        putValue("ram", metrics.ramUsedMb + " / " + metrics.ramTotalMb + " MB");
        putValue("ramPct", metrics.ramPercent + "%");
        putValue("gpu", rootLiveOverrides.containsKey("gpu") ? rootLiveOverrides.get("gpu") : metrics.gpuLoad);
        putValue("temp", rootLiveOverrides.containsKey("temp") ? rootLiveOverrides.get("temp") : metrics.maxTemperature);
        putValue("tempSource", rootLiveOverrides.containsKey("tempSource") ? rootLiveOverrides.get("tempSource") : metrics.temperatureSource);
        putValue("battery", metrics.batteryPercent < 0 ? "N/A" : metrics.batteryPercent + "%");
        putValue("batteryTemp", metrics.batteryTemperature);
        putValue("batteryVoltage", metrics.batteryVoltage);
        putValue("storage", metrics.storageFreeGb + " GB free / " + metrics.storageTotalGb + " GB");
        putValue("storagePct", metrics.storagePercent + "% used");
        putValue("frequency", rootLiveOverrides.containsKey("frequency") ? rootLiveOverrides.get("frequency") : metrics.cpuFrequency);
        putValue("uptime", metrics.uptime);
        putValue("kernel", metrics.kernel);
        putValue("netDown", formatRate(rxRate));
        putValue("netUp", formatRate(txRate));
        SparklineView cpuGraph = liveGraphs.get("cpu");
        SparklineView ramGraph = liveGraphs.get("ram");
        if (cpuGraph != null) cpuGraph.addValue(metrics.cpuPercent);
        if (ramGraph != null) ramGraph.addValue(metrics.ramPercent);
    }

    private void putValue(String key, String value) {
        TextView view = liveValues.get(key);
        if (view != null) view.setText(value == null || value.isEmpty() ? "N/A" : value);
    }

    private String formatRate(long bytesPerSecond) {
        if (bytesPerSecond < 1024) return bytesPerSecond + " B/s";
        if (bytesPerSecond < 1024 * 1024) return String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0);
        return String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0));
    }

    private void checkRootAtStartup() {
        if (rootProbeRunning) return;
        rootProbeRunning = true;
        rootStatusMessage = "Ellenőrzés folyamatban: su -c id -u";
        updateRootStatus();
        executor.execute(() -> {
            RootAccess.Result result = RootAccess.probe();
            rootGranted = result.granted;
            rootStatusMessage = result.message;
            rootProbeRunning = false;
            runOnUiThread(() -> {
                updateRootStatus();
                if (rootCheck != null) rootCheck.setChecked(rootGranted);
                if ("drivers".equals(currentScreen)) showDrivers();
                else if ("tree".equals(currentScreen)) showDeviceTree();
                else if ("device".equals(currentScreen)) showDeviceInfo();
                else if ("monitor".equals(currentScreen) && rootGranted) {
                    rootLiveOverrides.clear();
                    loadRootLiveMetrics();
                    handler.removeCallbacks(rootMetricsLoop);
                    handler.postDelayed(rootMetricsLoop, 8000);
                }
            });
        });
    }

    private void updateRootStatus() {
        if (rootStatusView == null) return;
        if (rootProbeRunning) {
            rootStatusView.setText("ROOT: ELLENŐRZÉS FOLYAMATBAN");
            rootStatusView.setTextColor(ORANGE_SOFT);
        } else if (rootGranted) {
            rootStatusView.setText("ROOT: ENGEDÉLYEZVE  //  UID 0");
            rootStatusView.setTextColor(GREEN);
        } else {
            rootStatusView.setText("ROOT: NEM ELÉRHETŐ  //  " + rootStatusMessage);
            rootStatusView.setTextColor(MUTED);
        }
    }

    private void loadRootDriverInventory() {
        if (rootDriverView == null || !"drivers".equals(currentScreen)) return;
        if (!rootGranted) {
            rootDriverView.setText(rootProbeRunning
                    ? "Root-jogosultság ellenőrzése folyamatban…"
                    : "A root-hozzáférés nem aktív. Ellenőrizd a rootkezelő engedélyeit, majd próbáld újra.");
            return;
        }
        if (rootInventoryRunning) return;
        rootInventoryRunning = true;
        rootDriverView.setText("Root UID 0 igazolva. Élő kernel- és driverleltár lekérdezése…");
        executor.execute(() -> {
            RootAccess.Result result = RootAccess.runReadOnly(
                    RootAccess.driverInventoryCommand(), 25000, 1024 * 1024);
            final String snapshot;
            if (result.status == RootAccess.Status.OK && !result.output.trim().isEmpty()) {
                snapshot = PrivacyFilter.redactText(result.output);
            } else {
                snapshot = "A root parancs nem tudta lekérdezni a kernel-inventoryt.\n"
                        + "Állapot: " + result.status + "\n" + result.message
                        + (result.output.isEmpty() ? "" : "\n\n" + PrivacyFilter.redactText(result.output));
            }
            runOnUiThread(() -> {
                rootInventoryRunning = false;
                if (rootDriverView != null && "drivers".equals(currentScreen)) {
                    rootDriverView.setText(snapshot);
                }
            });
        });
    }

    private void loadRootLiveMetrics() {
        if (!rootGranted || rootMetricsRunning || !"monitor".equals(currentScreen)) return;
        rootMetricsRunning = true;
        executor.execute(() -> {
            RootAccess.Result result = RootAccess.runReadOnly(
                    RootAccess.liveMetricsCommand(), 10000, 32768);
            final Map<String, String> parsed = new LinkedHashMap<>();
            if (result.status == RootAccess.Status.OK) {
                String highestSource = "";
                double highestC = -1000;
                for (String line : result.output.split("\\r?\\n")) {
                    if (line.startsWith("GPU_LOAD=")) {
                        String value = line.substring("GPU_LOAD=".length()).trim().replace("%", "");
                        if (value.matches("\\d{1,3}(?:\\.\\d+)?")) parsed.put("gpu", value + "%");
                    } else if (line.startsWith("CPU0_FREQ_KHZ=")) {
                        try {
                            long khz = Long.parseLong(line.substring("CPU0_FREQ_KHZ=".length()).trim());
                            if (khz > 0) parsed.put("frequency", String.format(Locale.US, "%.0f MHz", khz / 1000.0));
                        } catch (NumberFormatException ignored) { }
                    } else if (line.startsWith("THERMAL|")) {
                        String[] parts = line.split("\\|", 4);
                        if (parts.length == 4) {
                            try {
                                double c = Double.parseDouble(parts[3].trim());
                                if (c > 1000) c /= 1000.0;
                                if (c >= -10 && c < 160 && c > highestC) {
                                    highestC = c;
                                    highestSource = parts[2].trim().isEmpty() ? parts[1] : parts[2].trim();
                                }
                            } catch (NumberFormatException ignored) { }
                        }
                    }
                }
                if (highestC > -1000) {
                    parsed.put("temp", String.format(Locale.US, "%.1f °C", highestC));
                    parsed.put("tempSource", highestSource);
                }
            }
            runOnUiThread(() -> {
                rootMetricsRunning = false;
                if ("monitor".equals(currentScreen)) {
                    rootLiveOverrides.putAll(parsed);
                    for (Map.Entry<String, String> entry : parsed.entrySet()) putValue(entry.getKey(), entry.getValue());
                }
            });
        });
    }

    private void loadRootBootInfo() {
        if (!rootGranted || rootBootRunning || rootBootView == null || !"device".equals(currentScreen)) return;
        rootBootRunning = true;
        rootBootView.setText("Root jogosultsággal olvasható bootadatok lekérdezése…");
        executor.execute(() -> {
            RootAccess.Result result = RootAccess.runReadOnly(
                    RootAccess.bootDiagnosticsCommand(), 12000, 128 * 1024);
            final String text = result.status == RootAccess.Status.OK
                    ? PrivacyFilter.redactText(result.output)
                    : "A root által elérhető bootadatok lekérdezése sikertelen: " + result.message;
            runOnUiThread(() -> {
                rootBootRunning = false;
                if (rootBootView != null && "device".equals(currentScreen)) rootBootView.setText(text);
            });
        });
    }

    private void loadRootDeviceTree() {
        if (!rootGranted || rootTreeRunning || rootTreeView == null || !"tree".equals(currentScreen)) return;
        rootTreeRunning = true;
        rootTreeView.setText("Root UID 0 igazolva. Aktív Device Tree / FDT keresése…");
        executor.execute(() -> {
            String resultText = "";
            String model = "";
            String compatible = "";
            RootAccess.Result blob = RootAccess.runReadOnlyBinary(
                    RootAccess.fdtBlobCommand(), 15000, 8 * 1024 * 1024);
            if (blob.status == RootAccess.Status.OK && blob.data.length >= 40) {
                String parsed = DeviceTreeParser.parse(blob.data);
                if (parsed.startsWith("# Parsed FDT structure")) {
                    resultText = parsed;
                    model = extractFdtProperty(parsed, "/model = ");
                    compatible = extractFdtProperty(parsed, "/compatible = ");
                }
            }
            if (resultText.isEmpty()) {
                RootAccess.Result tree = RootAccess.runReadOnly(
                        RootAccess.deviceTreeInventoryCommand(), 25000, 2 * 1024 * 1024);
                if (tree.status == RootAccess.Status.OK && !tree.output.trim().isEmpty()) {
                    resultText = PrivacyFilter.redactText(tree.output);
                    model = extractRootField(tree.output, "MODEL=");
                    compatible = extractRootField(tree.output, "COMPATIBLE=");
                } else {
                    resultText = "Az aktív FDT blob és a root által olvasható Device Tree könyvtár sem érhető el.\n"
                            + "FDT: " + blob.message + "\nDevice Tree: " + tree.message;
                }
            }
            final String display = limitScreenText(resultText, 240000);
            final String displayModel = model;
            final String displayCompatible = compatible;
            runOnUiThread(() -> {
                rootTreeRunning = false;
                if (!"tree".equals(currentScreen)) return;
                if (rootTreeView != null) rootTreeView.setText(display);
                if (rootTreeModelView != null && !displayModel.isEmpty()) rootTreeModelView.setText(displayModel.replace('|', ' '));
                if (rootTreeCompatibleView != null && !displayCompatible.isEmpty()) rootTreeCompatibleView.setText(displayCompatible.replace('|', ' '));
            });
        });
    }

    private String extractRootField(String output, String prefix) {
        for (String line : output.split("\\r?\\n")) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return "";
    }

    private String extractFdtProperty(String parsed, String prefix) {
        for (String line : parsed.split("\\r?\\n")) {
            int index = line.indexOf(prefix);
            if (index >= 0) return line.substring(index + prefix.length()).trim().replace("|", " ");
        }
        return "";
    }

    private String limitScreenText(String value, int maxChars) {
        if (value == null) return "";
        if (value.length() <= maxChars) return value;
        return value.substring(0, maxChars) + "\\n\\n[DISPLAY LIMIT: remaining "
                + (value.length() - maxChars) + " characters are retained in the ZIP export.]";
    }

    private void beginScreen(String name, String title) {
        currentScreen = name;
        liveValues.clear();
        liveGraphs.clear();
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(BG);
        // Android 15 enforces edge-to-edge for targetSdk 35. Apply the system-bar and
        // display-cutout safe insets to the root so the toolbar and scroll content stay clear.
        shell.setOnApplyWindowInsetsListener((view, insets) -> {
            int topInset;
            int bottomInset;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                topInset = safe.top;
                bottomInset = safe.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            // Some Android 10 vendor builds draw the MediaTek GoogleKeyState diagnostic
            // overlay over the first toolbar row. Keep our title below the status/overlay area.
            topInset = Math.max(topInset, getStatusBarHeight() + dp(hasLegacyMediatekDiagnosticOverlay() ? 52 : 26));
            view.setPadding(0, topInset, 0, bottomInset);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowInsets.CONSUMED : insets.consumeSystemWindowInsets();
        });
        shell.addView(buildToolbar(title), new LinearLayout.LayoutParams(-1, dp(68)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(16), dp(10), dp(16), dp(24));
        scroll.addView(page);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(shell);
        shell.post(shell::requestApplyInsets);
    }

    /** Avoid the known legacy MediaTek diagnostic banner without hiding system UI. */
    private boolean hasLegacyMediatekDiagnosticOverlay() {
        String identity = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL + " "
                + Build.HARDWARE + " " + Build.BOARD + " " + Build.DEVICE).toLowerCase(Locale.ROOT);
        return identity.contains("ulefone") || identity.contains("mt6771")
                || identity.contains("k71v1") || identity.contains("mediatek");
    }

    private int getStatusBarHeight() {
        int resource = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resource > 0 ? getResources().getDimensionPixelSize(resource) : dp(24);
    }

    private View buildToolbar(String title) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(6), dp(16), dp(6));
        bar.setBackgroundColor(Color.rgb(10, 13, 18));
        TextView back = new TextView(this);
        back.setText(currentScreen.equals("home") ? "◈" : "‹");
        back.setTextColor(ORANGE);
        back.setTextSize(29);
        back.setGravity(Gravity.CENTER);
        bar.addView(back, new LinearLayout.LayoutParams(dp(42), -1));
        back.setOnClickListener(v -> {
            if (!currentScreen.equals("home")) showHome();
        });

        if (currentScreen.equals("home")) {
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.mipmap.portcollector_icon);
            bar.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        }
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(8), 0, 0, 0);
        TextView brand = text(currentScreen.equals("home") ? "OASYS SYSTEMS" : title.toUpperCase(Locale.ROOT),
                currentScreen.equals("home") ? ORANGE : TEXT, 13, true);
        brand.setSingleLine(true);
        brand.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(brand);
        TextView sub = text(currentScreen.equals("home") ? "PORTCOLLECTOR  //  DEVICE INTELLIGENCE" : "OASYS  //  HARDWARE DIAGNOSTICS",
                MUTED, 8, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(sub);
        bar.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));

        TextView live = text("● LIVE", GREEN, 10, true);
        live.setGravity(Gravity.CENTER);
        bar.addView(live);
        return bar;
    }

    private void showHome() {
        beginScreen("home", "OASYS PortCollector");
        ImageView brandLogo = new ImageView(this);
        brandLogo.setImageResource(R.mipmap.portcollector_icon);
        brandLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brandLogo.setContentDescription("OASYS PortCollector");
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(-1, dp(166));
        logoParams.bottomMargin = dp(8);
        page.addView(brandLogo, logoParams);

        addSection("DEVICE LINK", "ESZKÖZKAPCSOLAT");
        LinearLayout hero = panel();
        hero.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.bottomMargin = dp(14);
        page.addView(hero, hp);
        TextView model = text(Build.MANUFACTURER.toUpperCase(Locale.ROOT) + "  /  " + Build.MODEL,
                TEXT, 18, true);
        hero.addView(model);
        hero.addView(text("BOARD  " + Build.BOARD + "     DEVICE  " + Build.DEVICE, ORANGE_SOFT, 11, true));
        hero.addView(text("SOC / HARDWARE  " + Build.HARDWARE + "     ABI  " + Build.SUPPORTED_ABIS[0],
                MUTED, 11, false));
        hero.addView(text("ANDROID  " + Build.VERSION.RELEASE + "  (API " + Build.VERSION.SDK_INT + ")",
                MUTED, 11, false));

        addSection("ROOT ACCESS", "ROOT-HOZZÁFÉRÉS");
        LinearLayout rootPanel = panel();
        page.addView(rootPanel);
        rootStatusView = text("ROOT: ELLENŐRZÉS FOLYAMATBAN", ORANGE_SOFT, 12, true);
        rootStatusView.setTextIsSelectable(true);
        rootPanel.addView(rootStatusView);
        rootPanel.addView(text("Induláskor valódi su -c id -u próbát végzünk. A driverek és "
                + "védett kerneladatok csak sikeres UID 0 ellenőrzés után kérdezhetők le.",
                MUTED, 10, false));
        Button rootRetry = actionButton("ROOT-ELLENŐRZÉS / ÚJRA", false);
        rootPanel.addView(rootRetry);
        rootRetry.setOnClickListener(v -> checkRootAtStartup());
        updateRootStatus();

        addSection("LIVE TELEMETRY", "VALÓS IDEJŰ ÁLLAPOT");
        LinearLayout first = horizontal();
        first.addView(metricCard("CPU LOAD", "cpu", "processzorhasználat", ORANGE), weighted());
        first.addView(metricCard("RAM USED", "ram", "MemAvailable alapján", BLUE), weighted());
        page.addView(first);
        LinearLayout second = horizontal();
        second.addView(metricCard("GPU LOAD", "gpu", "driverfüggő mérés", ORANGE_SOFT), weighted());
        second.addView(metricCard("THERMAL", "temp", "legmagasabb elérhető zóna", GREEN), weighted());
        page.addView(second);
        LinearLayout third = horizontal();
        third.addView(metricCard("BATTERY", "battery", "töltöttség", GREEN), weighted());
        third.addView(metricCard("CPU CLOCK", "frequency", "CPU0 pillanatnyi órajel", BLUE), weighted());
        page.addView(third);
        LinearLayout storageRow = horizontal();
        storageRow.addView(metricCard("INTERNAL STORAGE", "storage", "Android data filesystem", ORANGE), weighted());
        page.addView(storageRow);

        addSection("SYSTEM MODULES", "DIAGNOSZTIKAI MODULOK");
        addTileGrid(new String[][]{
                {"◉", "Élő rendszer monitor", "monitor"},
                {"▦", "Eszköz információk", "device"},
                {"⌘", "Device Tree / FDT", "tree"},
                {"⌁", "Driverek és modulok", "drivers"},
                {"⇩", "Adatgyűjtés / ZIP", "export"},
                {"◇", "Portolási összegzés", "summary"}
        });
        addFooter("OASYS  //  DEVICE PORTING INTELLIGENCE");
    }

    private void showMonitor() {
        beginScreen("monitor", "Élő rendszer monitor");
        addSection("REAL-TIME TELEMETRY", "ÉLŐ RENDSZER MONITOR");
        LinearLayout cpu = panel();
        page.addView(cpu);
        addLiveBigValue(cpu, "CPU TERHELÉS", "cpu", ORANGE);
        SparklineView cpuGraph = new SparklineView(this);
        cpuGraph.setLineColor(ORANGE);
        cpu.addView(cpuGraph, new LinearLayout.LayoutParams(-1, dp(94)));
        liveGraphs.put("cpu", cpuGraph);
        addLiveSub(cpu, "CPU0 PILLANATNYI ÓRAJEL", "frequency");

        LinearLayout ram = panel();
        page.addView(ram);
        addLiveBigValue(ram, "MEMÓRIAHASZNÁLAT", "ram", BLUE);
        addLiveSub(ram, "HASZNÁLAT", "ramPct");
        SparklineView ramGraph = new SparklineView(this);
        ramGraph.setLineColor(BLUE);
        ram.addView(ramGraph, new LinearLayout.LayoutParams(-1, dp(84)));
        liveGraphs.put("ram", ramGraph);

        LinearLayout row = horizontal();
        row.addView(metricCard("GPU LOAD", "gpu", "driver telemetry", ORANGE_SOFT), weighted());
        row.addView(metricCard("MAX THERMAL", "temp", "thermal zone", GREEN), weighted());
        page.addView(row);

        addSection("POWER & STORAGE", "ENERGIA ÉS TÁRHELY");
        LinearLayout power = panel();
        page.addView(power);
        addLiveSub(power, "AKKUMULÁTOR", "battery");
        addLiveSub(power, "AKKUMULÁTOR-HŐMÉRSÉKLET", "batteryTemp");
        addLiveSub(power, "AKKUMULÁTOR-FESZÜLTSÉG", "batteryVoltage");
        addLiveSub(power, "HŐMÉRŐ ZÓNA", "tempSource");
        LinearLayout storage = panel();
        page.addView(storage);
        addLiveSub(storage, "BELSŐ TÁRHELY", "storage");
        addLiveSub(storage, "FOGLALTSÁG", "storagePct");

        addSection("NETWORK & KERNEL", "HÁLÓZAT ÉS KERNEL");
        LinearLayout system = panel();
        page.addView(system);
        addLiveSub(system, "LETÖLTÉS", "netDown");
        addLiveSub(system, "FELTÖLTÉS", "netUp");
        addLiveSub(system, "ÜZEMIDŐ", "uptime");
        addLiveSub(system, "KERNEL", "kernel");
        if (rootGranted) {
            rootLiveOverrides.clear();
            loadRootLiveMetrics();
            handler.removeCallbacks(rootMetricsLoop);
            handler.postDelayed(rootMetricsLoop, 8000);
        }
        addFooter("A grafikonok az alkalmazás futása közben mintavételezett adatokat mutatják.");
    }

    private void showDeviceInfo() {
        beginScreen("device", "Eszköz információk");
        addSection("IDENTITY & PLATFORM", "ESZKÖZ ÉS PLATFORM");
        LinearLayout info = panel();
        page.addView(info);
        infoRow(info, "Gyártó", Build.MANUFACTURER);
        infoRow(info, "Márka", Build.BRAND);
        infoRow(info, "Modell", Build.MODEL);
        infoRow(info, "Device codename", Build.DEVICE);
        infoRow(info, "Board", Build.BOARD);
        infoRow(info, "Product", Build.PRODUCT);
        infoRow(info, "Hardware", Build.HARDWARE);
        infoRow(info, "Bootloader", Build.BOOTLOADER);
        infoRow(info, "Build fingerprint", Build.FINGERPRINT);
        infoRow(info, "Android", Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT);
        infoRow(info, "Security patch", Build.VERSION.SDK_INT >= 23 ? Build.VERSION.SECURITY_PATCH : "N/A");
        infoRow(info, "Supported ABI", join(Build.SUPPORTED_ABIS));
        addSection("KERNEL & CPU", "KERNEL ÉS PROCESSZOR");
        textBlock("KERNEL VERSION", kernelVersionText());
        textBlock("CPU INFO", DeviceMetrics.readText("/proc/cpuinfo"));
        addSection("MEMORY & BOOT", "MEMÓRIA ÉS INDÍTÁS");
        textBlock("MEMORY MAP (NON-ROOT VIEW)", DeviceMetrics.readText("/proc/meminfo"));
        textBlock("BOOT COMMAND LINE (APP ACCESS)", DeviceMetrics.readText("/proc/cmdline"));
        addSection("ROOT-ACCESSIBLE BOOT DATA", "ROOT-OS INDÍTÁSI ADATOK");
        rootBootView = textBlock("BOOT DIAGNOSTICS", rootGranted
                ? "Root bootadatok betöltése…" : (rootProbeRunning
                ? "Root-ellenőrzés folyamatban…" : "Root nélkül egyes kernelindítási adatok nem olvashatók."));
        if (rootGranted) loadRootBootInfo();
        addFooter("A rendszer által elrejtett mezők csak igazolt root-hozzáféréssel kérdezhetők le.");
    }

    private void showDeviceTree() {
        beginScreen("tree", "Device Tree / FDT");
        addSection("ACTIVE DEVICE TREE", "AKTÍV DEVICE TREE");
        LinearLayout card = panel();
        page.addView(card);
        String model = DeviceMetrics.readText("/proc/device-tree/model");
        if (model.isEmpty()) model = DeviceMetrics.readText("/sys/firmware/devicetree/base/model");
        String compatible = DeviceMetrics.readText("/proc/device-tree/compatible");
        if (compatible.isEmpty()) compatible = DeviceMetrics.readText("/sys/firmware/devicetree/base/compatible");
        rootTreeModelView = infoRow(card, "Model", model.isEmpty()
                ? (rootGranted ? "Root lekérdezés folyamatban…" : "Root hozzáférés szükséges / nem publikált")
                : model.replace('\0', ' '));
        rootTreeCompatibleView = infoRow(card, "Compatible", compatible.isEmpty()
                ? (rootGranted ? "Root lekérdezés folyamatban…" : "Root hozzáférés szükséges / nem publikált")
                : compatible.replace('\0', ' '));
        addSection("LIVE TREE / FDT DATA", "ÉLŐ DEVICE TREE / FDT ADATOK");
        rootTreeView = textBlock("KERNEL DEVICE TREE INVENTORY",
                rootGranted ? "Root UID 0 igazolva. Device Tree betöltése…" :
                        (rootProbeRunning ? "Root-ellenőrzés folyamatban…" :
                                "A normál alkalmazás-hozzáférés nem látja az aktív Device Tree-t. Root engedélyezése után újra lekérdezhető."));
        if (rootGranted) loadRootDeviceTree();
        addFooter("Az FDT blobot elsőként binárisan olvassuk és parse-oljuk. Ha a kernel nem publikál blobot, a /proc/device-tree vagy sysfs property-fákat kérdezzük le.");
    }

    private void showDrivers() {
        beginScreen("drivers", "Driverek és modulok");
        if (rootGranted) {
            addSection("ROOT-VERIFIED LIVE DRIVER INVENTORY", "ROOT-OS ÉLŐ DRIVERLELTÁR");
            rootDriverView = textBlock("KERNEL MODULES / DEVICE BUSES / DRIVER BINDINGS",
                    "Root UID 0 igazolva. A kernel- és buszleltár betöltése…");
            Button refreshDrivers = actionButton("DRIVERLELTÁR FRISSÍTÉSE", false);
            page.addView(refreshDrivers);
            refreshDrivers.setOnClickListener(v -> loadRootDriverInventory());
            loadRootDriverInventory();
            handler.removeCallbacks(rootDriverLoop);
            handler.postDelayed(rootDriverLoop, 8000);
            addSection("INVENTORY NOTES", "LELTÁR MEGJEGYZÉSEK");
            textBlock("READ-ONLY COLLECTION",
                    "A lista a futó kernelből származik. A betöltött modulok mellett a beépített drivereket is megjeleníti a busz-regisztráció és az eszközkapcsolatok alapján. "
                            + "A hiányzó buszok és sysfs mezők kernel-/gyártófüggők.");
        } else {
            addSection("ROOT ACCESS REQUIRED", "ROOT-HOZZÁFÉRÉS");
            rootDriverView = textBlock("PRIVILEGED DRIVER INVENTORY",
                    rootProbeRunning ? "Root-ellenőrzés folyamatban…" :
                            "A root-hozzáférés nem igazolt. A védett driver- és moduladatok nem olvashatók az alkalmazás UID-jével.");
            Button refreshRoot = actionButton("ROOT-ELLENŐRZÉS / ÚJRA", false);
            page.addView(refreshRoot);
            refreshRoot.setOnClickListener(v -> checkRootAtStartup());
            addSection("NON-ROOT VIEW", "ROOT NÉLKÜLI ALAPNÉZET");
            textBlock("LOADED MODULES  //  /proc/modules", loadedModulesText());
            for (String path : new String[]{"/sys/bus/platform/devices", "/sys/bus/i2c/devices",
                    "/sys/bus/spi/devices", "/sys/bus/usb/devices", "/sys/bus/mmc/devices"}) {
                textBlock(path, listDeviceDirectory(path));
            }
        }
        Button rootExport = actionButton("ROOT-OS KERNELADATOK / ZIP EXPORT", false);
        page.addView(rootExport);
        rootExport.setOnClickListener(v -> showExport());
        addFooter(rootGranted
                ? "Root UID 0 aktív. Az élő leltár nyolc másodpercenként frissül."
                : "A root nélküli nézet csak az alkalmazás UID-je által olvasható adatokat mutatja.");
    }

    private void showSummary() {
        beginScreen("summary", "Portolási összegzés");
        addSection("PORTING READINESS", "PORTOLÁSI ADATÁLLAPOT");
        LinearLayout card = panel();
        page.addView(card);
        infoRow(card, "Device identity", Build.MANUFACTURER + " " + Build.MODEL);
        infoRow(card, "Platform", Build.BOARD + " / " + Build.HARDWARE);
        infoRow(card, "Architecture", join(Build.SUPPORTED_ABIS));
        infoRow(card, "Android baseline", Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT);
        infoRow(card, "Kernel", kernelVersionText());
        infoRow(card, "Device Tree", directoryAvailability("/sys/firmware/devicetree/base"));
        infoRow(card, "FDT blob", fileAvailability("/sys/firmware/fdt"));
        infoRow(card, "Platform devices", directoryCountStatus("/sys/bus/platform/devices"));
        infoRow(card, "I2C devices", directoryCountStatus("/sys/bus/i2c/devices"));
        infoRow(card, "SPI devices", directoryCountStatus("/sys/bus/spi/devices"));
        infoRow(card, "Loaded modules", moduleCountStatus());
        addSection("NEXT PORTING STEPS", "KÖVETKEZŐ PORTOLÁSI LÉPÉSEK");
        textBlock("RECOMMENDED FLOW",
                "01  Gyűjtsön teljes ZIP-profilt root nélkül.\n"
                + "02  Rootolt eszközön ismételje meg a root-only diagnosztikával.\n"
                + "03  Hasonlítsa össze a runtime FDT-t a gyári DTS-sel.\n"
                + "04  Ellenőrizze a memóriatérképet, reserved-memory blokkokat és IRQ-kat.\n"
                + "05  Azonosítsa az I2C/SPI/USB/platform drivereket és a firmware-fájlokat.\n"
                + "06  Csak ezután induljon a board DTS és a kernel driver portolása.");
        Button export = actionButton("TELJES PORTPROFIL EXPORTÁLÁSA", true);
        page.addView(export);
        export.setOnClickListener(v -> showExport());
    }

    private void showExport() {
        beginScreen("export", "Adatgyűjtés és export");
        addSection("COLLECTION PROFILE", "GYŰJTÉSI PROFIL");
        LinearLayout intro = panel();
        page.addView(intro);
        TextView introText = text("TELJES ESZKÖZPROFIL", ORANGE, 16, true);
        intro.addView(introText);
        intro.addView(text("Firmware, UEFI, Linux kernel és device-tree portoláshoz optimalizált diagnosztikai csomag.",
                TEXT, 13, false));
        addSection("DATA CATEGORIES", "GYŰJTENDŐ ADATOK");
        LinearLayout categories = panel();
        page.addView(categories);
        for (String value : new String[]{
                "Android build, system property-k és boardazonosítás",
                "Bootloader / AVB / vbmeta / slot runtime property-k",
                "Partíciónevek, block eszközök és eMMC/MMC metaadatok",
                "CPU-topológia, órajelek, RAM és GPU",
                "Device Tree / FDT strukturált export",
                "platform / I2C / SPI / USB / MMC eszközök",
                "driverek, kernelmodulok és firmware-leltár",
                "partíciók, mountok és fájlrendszerek",
                "bootparaméterek, HAL / VINTF / szolgáltatások",
                "kijelző, kamera, szenzorok és bemeneti eszközök",
                "thermal, power, regulator és devfreq",
                "hálózati interfészek és I/O statisztikák"}) {
            TextView item = text("•  " + value, TEXT, 12, false);
            item.setPadding(dp(4), dp(4), dp(4), dp(4));
            categories.addView(item);
        }

        rootCheck = new CheckBox(this);
        rootCheck.setText("Root-only adatok gyűjtése (ajánlott, ha az eszköz rootolt)");
        rootCheck.setTextColor(ORANGE_SOFT);
        rootCheck.setTextSize(13);
        rootCheck.setButtonTintList(android.content.res.ColorStateList.valueOf(ORANGE));
        rootCheck.setChecked(rootGranted);
        page.addView(rootCheck);
        TextView rootNote = text("Az alkalmazás már induláskor ellenőrzi a rootot. Jelenlegi állapot: "
                + (rootGranted ? "UID 0 elérhető." : "root nincs engedélyezve vagy nem érhető el.")
                + " A ZIP-export előtt is újra ellenőrizzük a jogosultságot; megtagadás esetén "
                + "a root nélküli adatok továbbra is menthetők.",
                MUTED, 11, false);
        page.addView(rootNote);
        TextView validationNote = text("Armor 8 validáció: a ZIP elmenti az Android által publikált AVB / bootloader / slot jelzéseket, a by-name partíciólistát és az eMMC/MMC metaadatokat. A tényleges Fastboot getvar adatokhoz külön host oldali gyűjtés szükséges; az alkalmazás nem vált át Fastboot módba.",
                ORANGE_SOFT, 11, false);
        validationNote.setPadding(0, dp(8), 0, dp(8));
        page.addView(validationNote);

        Button choose = actionButton("⌁  MENTÉSI KÖNYVTÁR KIVÁLASZTÁSA", false);
        page.addView(choose);
        choose.setOnClickListener(v -> chooseDirectory());
        exportStatus = text(treeUri == null ? "Nincs kiválasztott mentési könyvtár." : "Mentési cél kiválasztva.",
                MUTED, 11, false);
        page.addView(exportStatus);
        collectButton = actionButton("▶  ADATGYŰJTÉS INDÍTÁSA  /  ZIP EXPORT", true);
        collectButton.setEnabled(treeUri != null);
        page.addView(collectButton);
        collectButton.setOnClickListener(v -> confirmAndCollect());
        addFooter("A ZIP helyben készül. Nincs hálózati feltöltés, nincs nyers partícióolvasás és nincs rendszerpartíció-írás.");
    }

    private void addTileGrid(String[][] tiles) {
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout row = horizontal();
            addTile(row, tiles[i]);
            if (i + 1 < tiles.length) addTile(row, tiles[i + 1]);
            page.addView(row);
        }
    }

    private void addTile(LinearLayout row, String[] item) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(12), dp(14), dp(12), dp(14));
        tile.setBackground(round(PANEL, ORANGE, 1, dp(12)));
        TextView glyph = text(item[0], ORANGE, 26, true);
        glyph.setGravity(Gravity.CENTER);
        tile.addView(glyph);
        TextView label = text(item[1], TEXT, 12, true);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(5), 0, 0);
        tile.addView(label);
        LinearLayout.LayoutParams lp = weighted();
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(tile, lp);
        tile.setOnClickListener(v -> navigate(item[2]));
    }

    private void navigate(String screen) {
        switch (screen) {
            case "monitor": showMonitor(); break;
            case "device": showDeviceInfo(); break;
            case "tree": showDeviceTree(); break;
            case "drivers": showDrivers(); break;
            case "export": showExport(); break;
            case "summary": showSummary(); break;
            default: showHome();
        }
    }

    private LinearLayout metricCard(String label, String key, String subtitle, int color) {
        LinearLayout card = panel();
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.setMargins(dp(4), dp(4), dp(4), dp(4));
        TextView top = text(label, color, 10, true);
        card.addView(top);
        TextView value = text("--", TEXT, 21, true);
        value.setPadding(0, dp(7), 0, dp(2));
        card.addView(value);
        TextView sub = text(subtitle, MUTED, 9, false);
        card.addView(sub);
        liveValues.put(key, value);
        return card;
    }

    private void addLiveBigValue(LinearLayout card, String label, String key, int color) {
        card.addView(text(label, color, 11, true));
        TextView value = text("--", TEXT, 27, true);
        value.setPadding(0, dp(3), 0, dp(4));
        card.addView(value);
        liveValues.put(key, value);
    }

    private void addLiveSub(LinearLayout card, String label, String key) {
        LinearLayout row = horizontal();
        TextView left = text(label, MUTED, 10, true);
        TextView right = text("--", TEXT, 12, true);
        right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(right);
        card.addView(row);
        liveValues.put(key, right);
    }

    private LinearLayout panel() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(PANEL, Color.rgb(53, 65, 82), 1, dp(12)));
        return card;
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, -2, 1);
    }

    private void addSection(String code, String label) {
        TextView section = text(code + "   /   " + label, ORANGE, 10, true);
        section.setLetterSpacing(0.06f);
        section.setPadding(dp(3), dp(12), dp(3), dp(7));
        page.addView(section);
    }

    private TextView infoRow(LinearLayout parent, String key, String value) {
        LinearLayout row = horizontal();
        TextView left = text(key, MUTED, 11, false);
        TextView right = text(value == null || value.isEmpty() ? "N/A" : value, TEXT, 11, true);
        right.setGravity(Gravity.RIGHT);
        right.setMaxWidth(dp(210));
        right.setMaxLines(3);
        right.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(right);
        row.setPadding(0, dp(6), 0, dp(6));
        parent.addView(row);
        View divider = new View(this);
        divider.setBackgroundColor(0x22394659);
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        return right;
    }

    private TextView textBlock(String title, String value) {
        LinearLayout card = panel();
        card.addView(text(title, ORANGE_SOFT, 10, true));
        TextView content = text(value == null || value.isEmpty()
                ? "Nincs adat, vagy az Android / SELinux hozzáférési szabályai korlátozzák." : value,
                TEXT, 10, false);
        content.setTextIsSelectable(true);
        content.setPadding(0, dp(8), 0, 0);
        card.addView(content);
        page.addView(card);
        return content;
    }

    private void addFooter(String message) {
        TextView footer = text(message, MUTED, 10, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(8), dp(20), dp(8), dp(12));
        page.addView(footer);
        TextView logo = text("OASYS SYSTEMS   //   SECURE LOCAL DIAGNOSTICS", ORANGE, 9, true);
        logo.setGravity(Gravity.CENTER);
        page.addView(logo);
    }

    private Button actionButton(String label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(primary ? Color.BLACK : ORANGE_SOFT);
        button.setPadding(dp(8), dp(10), dp(8), dp(10));
        button.setBackground(round(primary ? ORANGE : PANEL_ALT, ORANGE, 1, dp(10)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(6));
        button.setLayoutParams(lp);
        return button;
    }

    private TextView text(String value, int color, float size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable round(int fill, int stroke, int strokeWidth, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(Math.max(1, dp(strokeWidth)), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String join(String[] values) {
        if (values == null || values.length == 0) return "N/A";
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(", ");
            out.append(value);
        }
        return out.toString();
    }

    private String listDirectory(String path) {
        File dir = new File(path);
        File[] children = dir.listFiles();
        if (children == null) return directoryAccessMessage(dir);
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(children.length, 250); i++) {
            File item = children[i];
            out.append(item.getName());
            if (item.isDirectory()) out.append("/");
            out.append('\n');
        }
        return out.length() == 0 ? "A könyvtár olvasható, de üres (0 bejegyzés)." : out.toString();
    }

    private String listDeviceDirectory(String path) {
        File dir = new File(path);
        File[] children = dir.listFiles();
        if (children == null) return directoryAccessMessage(dir);
        java.util.Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(children.length, 250); i++) {
            File item = children[i];
            String driver = "";
            try {
                File driverLink = new File(item, "driver");
                if (driverLink.exists()) driver = "  -> driver: " + driverLink.getCanonicalFile().getName();
            } catch (Exception ignored) { }
            String compatible = DeviceMetrics.readText(new File(item, "uevent").getAbsolutePath());
            out.append(item.getName()).append(driver);
            if (!compatible.isEmpty()) out.append("\n").append(PrivacyFilter.redactText(compatible).trim().replace('\n', ' '));
            out.append('\n');
        }
        return out.length() == 0 ? "A buszkönyvtár olvasható, de üres (0 eszköz)." : out.toString();
    }

    private String attributeAvailability(String path) {
        File attribute = new File(path);
        if (!attribute.exists()) return "Nem publikált / rejtett";
        if (!attribute.canRead()) return "Korlátozott (Android / SELinux)";
        return "Olvasás sikertelen vagy üres adat";
    }

    private String kernelVersionText() {
        String procVersion = DeviceMetrics.readText("/proc/version");
        if (!procVersion.isEmpty()) return procVersion;
        String fallback = System.getProperty("os.version");
        return fallback == null || fallback.trim().isEmpty()
                ? "N/A – a kernelverzió nem érhető el"
                : fallback.trim() + " (Java rendszerparaméterből)";
    }

    private String directoryAccessMessage(File dir) {
        if (!dir.exists()) return "Az útvonal nem létezik vagy a kernel nem publikálja ezt az interfészt.";
        if (!dir.isDirectory()) return "Az útvonal nem könyvtár.";
        if (!dir.canRead()) return "Olvasási hozzáférés korlátozott (Android / SELinux). Rootos ZIP-export szükséges a további vizsgálathoz.";
        return "A könyvtár tartalmát az Android / SELinux házirend nem teszi listázhatóvá. Ez nem bizonyítja, hogy nincsenek eszközök.";
    }

    private String directoryCountStatus(String path) {
        File dir = new File(path);
        File[] entries = dir.listFiles();
        if (entries == null) return dir.exists() ? "N/A – hozzáférés korlátozott" : "N/A – nem publikált / rejtett";
        return String.valueOf(entries.length);
    }

    private String directoryAvailability(String path) {
        File dir = new File(path);
        File[] entries = dir.listFiles();
        if (entries == null) return dir.exists() ? "Korlátozott (Android / SELinux)" : "Nem publikált / rejtett";
        return "Elérhető (" + entries.length + " bejegyzés)";
    }

    private String fileAvailability(String path) {
        File file = new File(path);
        if (!file.exists()) return "Nem publikált / rejtett";
        if (!file.isFile()) return "Nem szabályos fájl";
        if (!file.canRead()) return "Korlátozott – rootos export szükséges";
        return "Olvasható az alkalmazás számára";
    }

    private String loadedModulesText() {
        File modules = new File("/proc/modules");
        if (!modules.exists()) return "A kernel nem publikálja a /proc/modules interfészt.";
        if (!modules.canRead()) return "A /proc/modules olvasását az Android / SELinux korlátozza. Rootos ZIP-export kérdezheti le.";
        String content = DeviceMetrics.readText("/proc/modules");
        return content.isEmpty()
                ? "A lista üres vagy a kernel / SELinux korlátozza a tartalom olvasását; ebből nem állapítható meg a modulok hiánya."
                : content;
    }

    private String moduleCountStatus() {
        String content = DeviceMetrics.readText("/proc/modules");
        if (!content.isEmpty()) return String.valueOf(content.split("\n").length);
        File modules = new File("/proc/modules");
        if (!modules.exists()) return "N/A – nem publikált";
        if (!modules.canRead()) return "N/A – hozzáférés korlátozott";
        return "N/A – üres vagy rejtett lista";
    }

    private byte[] readBinary(String path, int maxBytes) {
        File file = new File(path);
        if (!file.isFile() || !file.canRead()) return new byte[0];
        try (FileInputStream input = new FileInputStream(file);
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int n;
            while ((n = input.read(buffer)) != -1 && total < maxBytes) {
                int allowed = Math.min(n, maxBytes - total);
                output.write(buffer, 0, allowed);
                total += allowed;
            }
            return output.toByteArray();
        } catch (Exception ignored) { return new byte[0]; }
    }

    private void chooseDirectory() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_DIRECTORY);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_DIRECTORY || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        treeUri = data.getData();
        try {
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(treeUri, flags);
        } catch (SecurityException ignored) { }
        if (currentScreen.equals("export")) showExport();
    }

    private void confirmAndCollect() {
        if (treeUri == null) return;
        if (rootCheck != null && rootCheck.isChecked()) {
            new AlertDialog.Builder(this)
                    .setTitle("Root-hozzáférés")
                    .setMessage("A root módban a védett kernel- és memóriaadatok olvasását is megkíséreljük. Csak előre rögzített, olvasási célú lekérdezéseket futtatunk: partíciót nem írunk, nem formázunk, nem csatolunk és nem törlünk. Folytatja?")
                    .setNegativeButton("Root nélkül", (d, w) -> startCollection(false))
                    .setPositiveButton("Root engedélyezése", (d, w) -> startCollection(true))
                    .show();
        } else startCollection(false);
    }

    private void startCollection(boolean tryRoot) {
        if (collectButton != null) collectButton.setEnabled(false);
        if (exportStatus != null) exportStatus.setText("Adatgyűjtés folyamatban…");
        Uri destinationTree = treeUri;
        executor.execute(() -> {
            Uri zipUri = null;
            try {
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                String safeDevice = (Build.MANUFACTURER + "_" + Build.MODEL).replaceAll("[^A-Za-z0-9._-]", "_");
                String filename = "OASYS_PortProfile_" + safeDevice + "_" + stamp + ".zip";
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(destinationTree,
                        DocumentsContract.getTreeDocumentId(destinationTree));
                zipUri = DocumentsContract.createDocument(getContentResolver(), parent, "application/zip", filename);
                if (zipUri == null) throw new IllegalStateException("A ZIP fájl létrehozása nem sikerült.");
                try (OutputStream output = getContentResolver().openOutputStream(zipUri, "w")) {
                    if (output == null) throw new IllegalStateException("A célmappa nem írható.");
                    DeviceCollector.collect(this, output, tryRoot,
                            message -> runOnUiThread(() -> {
                                if (exportStatus != null) exportStatus.setText(message);
                            }));
                }
                runOnUiThread(() -> new AlertDialog.Builder(this)
                        .setTitle("OASYS export kész")
                        .setMessage("A teljes eszközprofil ZIP elkészült a kiválasztott mappában.")
                        .setPositiveButton("Rendben", null).show());
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    if (exportStatus != null) exportStatus.setText("Hiba: " + message);
                    if (collectButton != null) collectButton.setEnabled(true);
                });
                if (zipUri != null) {
                    try { DocumentsContract.deleteDocument(getContentResolver(), zipUri); } catch (Exception ignored) { }
                }
            } finally {
                runOnUiThread(() -> {
                    if (collectButton != null) collectButton.setEnabled(true);
                });
            }
        });
    }
}