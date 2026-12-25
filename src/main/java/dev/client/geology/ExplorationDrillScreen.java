package dev.client.geology;

import dev.client.drill.DrillDiagnostics;
import dev.client.geology.layout.Rect;
import dev.client.geology.layout.TextFit;
import dev.client.geology.lidar.LidarClientCache;
import dev.client.geology.lidar.LidarView;
import dev.client.geology.lidar.LidarViewerScreen;
import dev.world.geology.CaveAnalyzer;
import dev.world.geology.ScannerUpgrade;
import dev.world.geology.exploration.ExplorationDrillBlockEntity;
import dev.world.geology.exploration.ExplorationDrillDiagnostic;
import dev.world.geology.exploration.ExplorationDrillMenu;
import dev.world.geology.exploration.PrecisionSurveyReport;
import dev.world.geology.ore.OreIdentification;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

/** One console with a replaceable report panel. Inventory slots never move between views. */
public final class ExplorationDrillScreen extends AbstractContainerScreen<ExplorationDrillMenu> {
    private static final String KEY = "gui.ores_and_drills.exploration_drill.";
    private static final Rect TELEMETRY = new Rect(8, 27, 86, 80);
    private static final Rect READOUT = new Rect(100, 27, 152, 80);
    private static final int INK = VanillaUi.TEXT;
    private static final int COPPER = VanillaUi.TEXT_WARNING;
    private static final int GRID = 0xFFA8A8A8;
    private static final int MINT = VanillaUi.TEXT_ACCENT;
    private static final int FADED = VanillaUi.TEXT_DIM;
    private static final int PAPER = VanillaUi.TEXT;
    private static final int BUTTON_Y = 113;
    private static final int BUTTON_W = 58;
    private static final int BUTTON_GAP = 4;
    private Button startButton;
    private Button stopButton;
    private Button reportButton;
    private Button viewerButton;
    private FontMeasure measure;
    private boolean showingReport;
    private int reportScroll;
    private int reportMaxScroll;
    @Nullable private PrecisionSurveyReport renderedReport;
    private List<ReportRow> reportLines = List.of();

    private record ReportRow(FormattedCharSequence text, int color) {}

    public ExplorationDrillScreen(ExplorationDrillMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = ExplorationDrillMenu.WIDTH;
        imageHeight = ExplorationDrillMenu.HEIGHT;
        inventoryLabelX = ExplorationDrillMenu.INVENTORY_X;
        inventoryLabelY = ExplorationDrillMenu.INVENTORY_Y - 12;
        LidarClientCache.requestSync(menu.lidarOwner());
    }

    @Override
    protected void init() {
        super.init();
        measure = new FontMeasure(font);
        renderedReport = null;
        reportLines = List.of();
        startButton =
                addRenderableWidget(
                        control(0, "start", () -> click(ExplorationDrillMenu.BUTTON_START)));
        stopButton =
                addRenderableWidget(
                        control(1, "stop", () -> click(ExplorationDrillMenu.BUTTON_STOP)));
        reportButton =
                addRenderableWidget(
                        control(
                                2,
                                "report.button",
                                () -> {
                                    showingReport = !showingReport;
                                    reportScroll = 0;
                                    updateControls();
                                }));
        viewerButton = addRenderableWidget(control(3, "view3d", this::openViewer));
        viewerButton.setTooltip(Tooltip.create(Component.translatable(KEY + "view3d.hint")));
        updateControls();
    }

    private Button control(int column, String key, Runnable action) {
        return Button.builder(Component.translatable(KEY + key), pressed -> action.run())
                .bounds(
                        leftPos + 8 + column * (BUTTON_W + BUTTON_GAP),
                        topPos + BUTTON_Y,
                        BUTTON_W,
                        20)
                .build();
    }

    /** Opens the existing interactive 3D view without changing the report selection. */
    private void openViewer() {
        if (minecraft == null || !menu.hasBorehole()) return;
        minecraft.setScreen(
                new LidarViewerScreen(
                        this,
                        Component.translatable(KEY + "view3d.title"),
                        menu.lidarOwner(),
                        menu::hole,
                        this::scene,
                        this::marks));
    }

    private LidarViewerScreen.Scene scene() {
        int top = menu.hole().getY() + 2;
        var report = menu.report();
        boolean finalView =
                menu.value(ExplorationDrillMenu.DATA_STATE)
                                == ExplorationDrillBlockEntity.STATE_DONE
                        && report != null
                        && report.site().equals(menu.hole());
        int bottom =
                Math.min(
                        finalView ? report.bottom() : menu.value(ExplorationDrillMenu.DATA_BOTTOM),
                        top - 8);
        return new LidarViewerScreen.Scene(4D, top, bottom, menu.hole().getY());
    }

    /** Four surface markers delimit the scanned cross section; no fictional drill bit. */
    private List<LidarView.Mark> marks() {
        BlockPos site = menu.hole();
        var rear = menu.surveyRear();
        var marks = new ArrayList<LidarView.Mark>(4);
        for (int x : new int[] {-1, 2})
            for (int z : new int[] {-1, 2}) {
                BlockPos point = site.relative(rear.getClockWise(), x - 1).relative(rear, z);
                marks.add(
                        new LidarView.Mark(
                                point.getX() + 0.5D,
                                point.getY() + 0.1D,
                                point.getZ() + 0.5D,
                                0xFF76D6C9,
                                4));
            }
        return marks;
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateControls();
    }

    private void updateControls() {
        int state = menu.value(ExplorationDrillMenu.DATA_STATE);
        boolean drilling =
                state == ExplorationDrillBlockEntity.STATE_DRILLING
                        || state == ExplorationDrillBlockEntity.STATE_NO_POWER;
        boolean synced = menu.value(ExplorationDrillMenu.DATA_CAPACITY) > 0;
        startButton.active = synced && !drilling;
        stopButton.active = synced && drilling;
        viewerButton.active = synced && menu.hasBorehole();
        reportButton.active = menu.report() != null;
        if (!reportButton.active) showingReport = false;
        reportButton.setMessage(
                Component.translatable(KEY + (showingReport ? "report.back" : "report.button")));
    }

    private List<ReportRow> compileReport(PrecisionSurveyReport report, int width) {
        var rows = new ArrayList<ReportRow>();
        row(
                rows,
                width,
                report.legacy() ? "report.legacy" : "console.layers",
                COPPER,
                report.layers());
        row(rows, width, "console.location", FADED, report.site().getX(), report.site().getZ());
        if (!report.legacy()) {
            if (CaveAnalyzer.installed(report.analyzer())) {
                row(rows, width, "console.cavities", FADED, report.cavities());
            } else {
                row(rows, width, "report.no_cave_analyzer", FADED);
            }
        }
        if (report.echoes().isEmpty()) row(rows, width, "dry", FADED);
        for (var echo : report.echoes()) {
            rows.add(new ReportRow(FormattedCharSequence.EMPTY, FADED));
            row(rows, width, "console.interval", MINT, echo.top(), echo.bottom());
            if (!report.legacy()) row(rows, width, "console.contacts", FADED, echo.contacts());
            if (echo.candidates().isEmpty()) row(rows, width, "analysis.unknown", PAPER);
            for (var candidate : echo.candidates()) {
                row(
                        rows,
                        width,
                        "candidate",
                        PAPER,
                        SurveyText.candidate(
                                OreIdentification.Source.ORE.ordinal(),
                                candidate.category(),
                                candidate.oreId()),
                        SurveyText.percent(candidate.probability()));
            }
        }
        if (!report.echoes().isEmpty() && !ScannerUpgrade.namesOres(report.scanner())) {
            row(rows, width, "analysis.classes_only", FADED);
        }
        if (report.truncated()) row(rows, width, "report.truncated", COPPER);
        return List.copyOf(rows);
    }

    private void row(List<ReportRow> rows, int width, String key, int color, Object... args) {
        for (var line : font.split(Component.translatable(KEY + key, args), width)) {
            rows.add(new ReportRow(line, color));
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        VanillaUi.panel(g, new Rect(leftPos, topPos, imageWidth, imageHeight));
        for (int i = 0; i < 36; i++) {
            var slot = menu.getSlot(i);
            VanillaUi.inset(g, new Rect(leftPos + slot.x, topPos + slot.y, 16, 16), 0xFF8B8B8B);
        }
        if (!showingReport) drawTelemetry(g, absolute(TELEMETRY));
        Rect r = showingReport ? absolute(new Rect(8, 27, imageWidth - 16, 80)) : absolute(READOUT);
        VanillaUi.inset(g, r, 0xFFD8D8D8);
        VanillaUi.separator(g, r.x() + 1, r.y() + 15, r.width() - 2);
        label(
                g,
                r.inset(5),
                0,
                Component.translatable(
                        KEY + (showingReport ? "console.report" : "console.profile")),
                MINT,
                false);
        Rect content = new Rect(r.x() + 5, r.y() + 19, r.width() - 10, r.height() - 24);
        if (showingReport) drawReport(g, content);
        else drawProfile(g, content, mouseX, mouseY);
    }

    private Rect absolute(Rect r) {
        return r.offset(leftPos, topPos);
    }

    private Rect reportBody() {
        return absolute(new Rect(13, 46, imageWidth - 26, 56));
    }

    private void label(GuiGraphics g, Rect r, int dy, Component text, int color, boolean center) {
        String fitted = TextFit.ellipsize(text.getString(), r.width(), measure);
        g.drawString(
                font,
                fitted,
                center ? r.centerX() - font.width(fitted) / 2 : r.x(),
                r.y() + dy,
                color,
                false);
    }

    private boolean running() {
        int state = menu.value(ExplorationDrillMenu.DATA_STATE);
        return state == ExplorationDrillBlockEntity.STATE_DRILLING
                || state == ExplorationDrillBlockEntity.STATE_NO_POWER;
    }

    private void drawTelemetry(GuiGraphics g, Rect plate) {
        VanillaUi.inset(g, plate, 0xFFD8D8D8);
        Rect r = plate.inset(5);
        var reason = menu.diagnostic();
        int led =
                switch (reason) {
                    case WAIT_CHUNK, WAIT_ENERGY, MOVED -> 0xFF9F5D25;
                    case RUNNING -> 0xFF268158;
                    default -> 0xFF606965;
                };
        g.fill(r.x(), r.y() + 1, r.x() + 4, r.y() + 5, led);
        label(
                g,
                new Rect(r.x() + 7, r.y(), r.width() - 7, r.height()),
                -1,
                Component.translatable(KEY + "console.status"),
                INK,
                false);
        Component state = drillingStatus();
        var stateLines = font.split(state, r.width());
        for (int i = 0; i < Math.min(2, stateLines.size()); ++i) {
            g.drawString(font, stateLines.get(i), r.x(), r.y() + 10 + i * 10, INK, false);
        }
        int capacity = menu.value(ExplorationDrillMenu.DATA_CAPACITY);
        int energy = menu.value(ExplorationDrillMenu.DATA_ENERGY);
        int span =
                menu.value(ExplorationDrillMenu.DATA_TOP)
                        - menu.value(ExplorationDrillMenu.DATA_BOTTOM);
        int layers =
                menu.value(ExplorationDrillMenu.DATA_TOP)
                        - menu.value(ExplorationDrillMenu.DATA_CURSOR);
        if (!menu.hasBorehole()) {
            span = 0;
            layers = 0;
        }
        label(g, r, 33, Component.translatable(KEY + "console.power"), INK, false);
        VanillaUi.bar(
                g,
                new Rect(r.x(), r.y() + 44, r.width(), 4),
                capacity > 0 ? (double) energy / capacity : 0,
                0xFFB32A20);
        label(
                g,
                r,
                51,
                Component.translatable(
                        KEY + "console.progress",
                        SurveyText.percent(span > 0 ? (double) layers / span : 0)),
                INK,
                false);
        VanillaUi.bar(
                g,
                new Rect(r.x(), r.y() + 63, r.width(), 4),
                span > 0 ? (double) layers / span : 0,
                0xFF529A7D);
    }

    private void drawProfile(GuiGraphics g, Rect r, int mouseX, int mouseY) {
        PrecisionSurveyReport report = menu.report();
        boolean live = running();
        if (report == null && !menu.hasBorehole()) {
            label(g, r, 12, Component.translatable(KEY + "console.footprint"), MINT, true);
            label(g, r, 30, Component.translatable(KEY + "console.awaiting"), FADED, true);
            return;
        }
        int high =
                !live && report != null
                        ? report.site().getY()
                        : menu.value(ExplorationDrillMenu.DATA_TOP);
        int low =
                !live && report != null
                        ? report.bottom()
                        : menu.value(ExplorationDrillMenu.DATA_BOTTOM);
        Rect plot = new Rect(r.x() + 40, r.y(), r.width() - 40, r.height() - 12);
        for (int i = 0; i < 5; i++) {
            int y = plot.y() + i * (plot.height() - 1) / 4;
            g.fill(plot.x(), y, plot.right(), y + 1, GRID);
        }
        label(
                g,
                new Rect(r.x(), r.y(), 39, r.height()),
                0,
                Component.literal("Y " + high),
                FADED,
                false);
        label(
                g,
                new Rect(r.x(), r.y(), 39, r.height()),
                plot.height() - 9,
                Component.literal("Y " + low),
                FADED,
                false);
        if (live) {
            int current = menu.value(ExplorationDrillMenu.DATA_CURSOR);
            int y = depthPixel(plot, high, low, current);
            if (y > plot.y()) g.fill(plot.x(), plot.y(), plot.right(), y, 0x406784B5);
            g.fill(plot.x(), y, plot.right(), y + 1, MINT);
            label(
                    g,
                    r,
                    r.height() - 9,
                    Component.translatable(KEY + "console.current", current),
                    MINT,
                    false);
        } else if (report != null) {
            PrecisionSurveyReport.Echo hovered = null;
            for (var echo : report.echoes()) {
                int first = depthPixel(plot, high, low, echo.top());
                int last = depthPixel(plot, high, low, echo.bottom());
                int y = Math.min(first, last);
                int end = Math.min(plot.bottom(), Math.max(y + 2, Math.max(first, last) + 1));
                var candidate = echo.candidates().isEmpty() ? null : echo.candidates().getFirst();
                int color =
                        candidate == null
                                ? COPPER
                                : 0xFF000000
                                        | SurveyText.color(
                                                OreIdentification.Source.ORE.ordinal(),
                                                candidate.category(),
                                                candidate.oreId());
                g.fill(plot.x(), y, plot.right(), end, color);
                if (mouseX >= plot.x() && mouseX < plot.right() && mouseY >= y && mouseY < end)
                    hovered = echo;
            }
            label(
                    g,
                    r,
                    r.height() - 9,
                    Component.translatable(KEY + "console.echoes", report.echoes().size()),
                    MINT,
                    false);
            if (hovered != null)
                DrillDiagnostics.enqueue(
                        this,
                        g,
                        font,
                        Component.translatable(
                                KEY + "console.interval", hovered.top(), hovered.bottom()));
        }
    }

    private static int depthPixel(Rect r, int high, int low, int y) {
        if (high <= low) return r.y();
        double part = Math.clamp(((double) high - y) / ((double) high - low), 0D, 1D);
        return r.y() + (int) Math.round(part * (r.height() - 1));
    }

    private void drawReport(GuiGraphics g, Rect r) {
        PrecisionSurveyReport report = menu.report();
        if (report == null) return;
        if (report != renderedReport || reportLines.isEmpty()) {
            renderedReport = report;
            reportScroll = 0;
            reportLines = compileReport(report, r.width() - 7);
        }
        int rowHeight = font.lineHeight + 2;
        reportMaxScroll = Math.max(0, reportLines.size() * rowHeight - r.height());
        reportScroll = Math.clamp(reportScroll, 0, reportMaxScroll);
        g.enableScissor(r.x(), r.y(), r.right() - 5, r.bottom());
        int first = reportScroll / rowHeight;
        for (int i = first; i < reportLines.size(); i++) {
            int y = r.y() + i * rowHeight - reportScroll;
            if (y + font.lineHeight > r.bottom()) break;
            var row = reportLines.get(i);
            g.drawString(font, row.text(), r.x(), y, row.color(), false);
        }
        g.disableScissor();
        if (reportMaxScroll > 0) {
            g.fill(r.right() - 3, r.y(), r.right(), r.bottom(), GRID);
            int thumb = Math.max(8, r.height() * r.height() / (reportMaxScroll + r.height()));
            int top = r.y() + (r.height() - thumb) * reportScroll / reportMaxScroll;
            g.fill(r.right() - 3, top, r.right(), top + thumb, MINT);
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (showingReport && reportBody().contains(x, y) && vertical != 0D) {
            reportScroll =
                    Math.clamp(reportScroll - (int) Math.round(vertical * 18), 0, reportMaxScroll);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (showingReport) {
            int scroll =
                    switch (key) {
                        case GLFW.GLFW_KEY_PAGE_UP -> reportScroll - reportBody().height();
                        case GLFW.GLFW_KEY_PAGE_DOWN -> reportScroll + reportBody().height();
                        case GLFW.GLFW_KEY_HOME -> 0;
                        case GLFW.GLFW_KEY_END -> reportMaxScroll;
                        default -> -1;
                    };
            if (scroll != -1 || key == GLFW.GLFW_KEY_PAGE_UP) {
                reportScroll = Math.clamp(scroll, 0, reportMaxScroll);
                return true;
            }
        }
        return super.keyPressed(key, scancode, modifiers);
    }

    private Component drillingStatus() {
        if (menu.value(ExplorationDrillMenu.DATA_CAPACITY) <= 0) return debug("sync");
        if (menu.diagnostic() == ExplorationDrillDiagnostic.WAIT_CHUNK) {
            return Component.translatable(KEY + "console.paused_chunk");
        }
        int state = menu.value(ExplorationDrillMenu.DATA_STATE);
        String key =
                switch (state) {
                    case ExplorationDrillBlockEntity.STATE_DRILLING -> "state.drilling";
                    case ExplorationDrillBlockEntity.STATE_DONE -> "state.done";
                    case ExplorationDrillBlockEntity.STATE_NO_POWER -> "state.no_power";
                    case ExplorationDrillBlockEntity.STATE_BLOCKED -> "state.done";
                    default -> "state.idle";
                };
        return Component.translatable(KEY + key);
    }

    private Component debug(String key, Object... args) {
        return Component.translatable(KEY + "debug." + key, args);
    }

    private Component energyLabel() {
        return Component.translatable(
                KEY + "energy",
                SurveyText.integer(menu.value(ExplorationDrillMenu.DATA_ENERGY)),
                SurveyText.integer(menu.value(ExplorationDrillMenu.DATA_CAPACITY)));
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        label(graphics, new Rect(10, 8, imageWidth - 40, 10), 0, title, PAPER, false);
        graphics.drawString(
                font,
                playerInventoryTitle,
                inventoryLabelX,
                inventoryLabelY,
                VanillaUi.TEXT,
                false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        Rect r = absolute(TELEMETRY);
        if (!showingReport
                && r.contains(mouseX, mouseY)
                && menu.value(ExplorationDrillMenu.DATA_CAPACITY) > 0) {
            var energy =
                    energyLabel()
                            .copy()
                            .append("\n")
                            .append(
                                    debug(
                                            "cost",
                                            SurveyText.integer(
                                                    menu.value(ExplorationDrillMenu.DATA_COST))));
            if (menu.hasBorehole()) {
                int top = menu.value(ExplorationDrillMenu.DATA_TOP);
                energy.append("\n")
                        .append(
                                debug(
                                        "depth",
                                        Math.max(
                                                0,
                                                top - menu.value(ExplorationDrillMenu.DATA_CURSOR)),
                                        Math.max(
                                                0,
                                                top
                                                        - menu.value(
                                                                ExplorationDrillMenu
                                                                        .DATA_BOTTOM))));
            }
            DrillDiagnostics.enqueue(this, graphics, font, energy);
        }
    }
}
