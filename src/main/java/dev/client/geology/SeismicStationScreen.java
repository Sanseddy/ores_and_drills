package dev.client.geology;

import dev.client.geology.layout.ColumnLayout;
import dev.client.geology.layout.Rect;
import dev.client.geology.layout.StationLayout;
import dev.client.geology.layout.TextFit;
import dev.client.geology.layout.VerticalScrollbar;
import dev.client.geology.lidar.ClientLidarMap;
import dev.client.geology.lidar.LidarClientCache;
import dev.client.geology.lidar.LidarObjectActions;
import dev.client.geology.lidar.LidarQuality;
import dev.client.geology.lidar.LidarRenderer;
import dev.client.geology.lidar.LidarView;
import dev.client.map.OreMapMarkers;
import dev.client.map.SeismicMapPoint;
import dev.network.SeismicFocusPayload;
import dev.network.SeismicStationRequestPayload;
import dev.network.SeismicSurveyListPayload;
import dev.network.SeismicSurveyMapPayload;
import dev.world.geology.CaveAnalyzer;
import dev.world.geology.OreFocus;
import dev.world.geology.ScannerUpgrade;
import dev.world.geology.SurveyMode;
import dev.world.geology.SurveyPreset;
import dev.world.geology.UpgradeModuleItem;
import dev.world.geology.lidar.LidarCoverage;
import dev.world.geology.lidar.LidarObject;
import dev.world.geology.station.SeismicStationBlockEntity;
import dev.world.geology.station.SeismicStationMenu;
import dev.world.geology.station.StationState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Station console in the style of vanilla containers. The left side is the interactive LiDAR view:
 * the point cloud the survey builds while it runs, refined by every later survey. The right side
 * holds four tabs вЂ” the survey itself (one detail slider with its estimates, start, progress),
 * the selected structure (details, copy coordinates, map waypoint), the survey log and the
 * equipment. Everything shown comes from what the server revealed and interpreted.
 */
public final class SeismicStationScreen extends AbstractContainerScreen<SeismicStationMenu> {
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 3;
    private static final int VIEW_BACKGROUND = 0xFF06090E;

    /** Choices remembered for this client session so reopening the console keeps them. */
    private static int lastPreset = 2;

    private static LidarRenderer.Mode lastMode = LidarRenderer.Mode.BOTH;

    private enum Tab {
        SCAN,
        OBJECT,
        LOG,
        EQUIPMENT
    }

    private Tab tab = Tab.SCAN;
    private int seenRevision = -1;
    private int selectedSurvey = -1;
    private int newestSeen = -1;
    private int selectedObject = -1;
    private int sidebarScroll;
    private int sidebarMaxScroll;
    private double sidebarDragOffset = -1;
    private Rect sidebarContent = Rect.EMPTY;
    private final List<AbstractWidget> sidebarWidgets = new ArrayList<>();
    private boolean openingChild;

    private FontMeasure measure;
    private StationLayout.Result layout;
    private final LidarView view;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Button> tabButtons = new ArrayList<>();
    private PresetSlider presetSlider;
    private Button startButton;
    private Button focusButton;
    private Button resetFocusButton;
    private List<String> focusOptions = List.of();
    private final Set<String> focusOres = new HashSet<>();
    private Set<String> eligibleFocusOres = Set.of();
    private ClientLidarMap focusMap;
    private int focusMapVersion = -1;
    private String focusHintKey = "";
    private final OreFilterPopup orePopup = new OreFilterPopup();
    private int popupMouseButton = -1;
    private Button stopButton;
    private Button modeButton;
    private Button resetViewButton;
    private Button centerButton;
    private Button qualityButton;
    private Button previousObjectButton;
    private Button nextObjectButton;
    private Button copyButton;
    private Button waypointButton;
    private Button previousSurveyButton;
    private Button nextSurveyButton;
    private ClearMapButton clearMapButton;
    private Boolean clearMapBusy;

    public SeismicStationScreen(SeismicStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        BlockPos site = menu.site();
        this.view = new LidarView(site.getX() + 0.5D, site.getY(), site.getZ() + 0.5D);
        LidarClientCache.requestSync(menu.stationPos());
    }

    // ------------------------------------------------------------------------------------------
    // Setup and layout

    @Override
    protected void init() {
        openingChild = false;
        measure = new FontMeasure(font);
        layout = computeLayout();
        imageWidth = layout.panel().width();
        imageHeight = layout.panel().height();
        super.init();
        tabButtons.clear();
        entries.clear();
        sidebarWidgets.clear();
        sidebarDragOffset = -1;
        for (Tab target : Tab.values()) {
            Button button =
                    addRenderableWidget(
                            Button.builder(tabLabel(target), b -> switchTab(target))
                                    .bounds(0, 0, 10, 10)
                                    .tooltip(Tooltip.create(text("tab." + key(target) + ".hint")))
                                    .build());
            tabButtons.add(button);
        }
        presetSlider = sidebarWidget(new PresetSlider());
        startButton = button(text("start"), text("start.hint"), this::startSurvey);
        eligibleFocusOres = Set.copyOf(menu.focusOres());
        focusOres.clear();
        focusOres.addAll(SeismicClientData.oreFocus(minecraft.level, menu.stationPos()));
        refreshFocusOptions();
        orePopup.close();
        focusHintKey = "";
        focusButton =
                sidebarWidget(
                        new OreControlButton(
                                Component.empty(),
                                text("focus.hint"),
                                false,
                                this::toggleFocusPopup));
        resetFocusButton =
                sidebarWidget(
                        new OreControlButton(
                                text("focus.reset"),
                                text("focus.reset"),
                                true,
                                () -> {
                                    focusOres.clear();
                                    onFocusChanged();
                                }));
        stopButton =
                button(
                        text("stop"),
                        text("stop.hint"),
                        () -> click(SeismicStationMenu.BUTTON_CANCEL));
        modeButton = button(Component.empty(), text("display.hint"), this::cycleDisplayMode);
        resetViewButton = button(text("view.reset"), text("view.reset.hint"), view::resetCamera);
        centerButton =
                button(text("view.center"), text("view.center.hint"), this::centerOnSelection);
        qualityButton =
                button(
                        Component.empty(),
                        text("quality.hint"),
                        () -> LidarQuality.set(LidarQuality.current().next()));
        previousObjectButton =
                button(text("object.previous"), text("object.previous.hint"), () -> stepObject(-1));
        nextObjectButton =
                button(text("object.next"), text("object.next.hint"), () -> stepObject(1));
        copyButton = button(text("object.copy"), text("object.copy.hint"), this::copySelection);
        waypointButton =
                button(text("object.waypoint"), text("object.waypoint.hint"), this::placeWaypoint);
        previousSurveyButton =
                button(text("survey.previous"), text("survey.previous.hint"), () -> stepSurvey(-1));
        nextSurveyButton =
                button(text("survey.next"), text("survey.next.hint"), () -> stepSurvey(1));
        clearMapButton =
                addRenderableWidget(new ClearMapButton(text("view.clear"), this::confirmClearMap));
        clearMapBusy = null;

        BooleanSupplier scan = () -> tab == Tab.SCAN;
        BooleanSupplier object = () -> tab == Tab.OBJECT;
        BooleanSupplier log = () -> tab == Tab.LOG;
        BooleanSupplier equipment = () -> tab == Tab.EQUIPMENT;
        entries.add(new TextEntry(this::equipmentSummary, scan));
        entries.add(new WidgetEntry(presetSlider, scan));
        entries.add(new TextEntry(this::presetLines, scan));
        entries.add(new FocusEntry(scan));
        entries.add(new RowEntry(startButton, stopButton, scan));
        entries.add(new BarEntry(this::progressLabel, this::progressFraction, 0xFF3FA34D, scan));
        entries.add(new TextEntry(this::frontLines, scan));
        entries.add(new BarEntry(this::energyLabel, this::energyFraction, 0xFFB83B3B, scan));
        entries.add(new WidgetEntry(modeButton, scan));
        entries.add(new RowEntry(resetViewButton, centerButton, scan));
        entries.add(new WidgetEntry(qualityButton, scan));

        entries.add(new RowEntry(previousObjectButton, nextObjectButton, object));
        entries.add(new TextEntry(this::objectLines, object));
        entries.add(new RowEntry(copyButton, waypointButton, object));

        entries.add(new RowEntry(previousSurveyButton, nextSurveyButton, log));
        entries.add(new TextEntry(this::surveyLines, log));

        entries.add(new TextEntry(this::scannerLines, equipment));
        entries.add(new TextEntry(this::analyzerLines, equipment));
        entries.add(new TextEntry(this::oreTableLines, equipment));
        updateWidgets();
        applyLayout();
    }

    private <T extends AbstractWidget> T sidebarWidget(T widget) {
        sidebarWidgets.add(widget);
        return addWidget(widget);
    }

    private Button button(Component label, Component hint, Runnable action) {
        return sidebarWidget(
                Button.builder(label, b -> action.run())
                        .bounds(0, 0, 10, BUTTON_HEIGHT)
                        .tooltip(Tooltip.create(hint))
                        .build());
    }

    private StationLayout.Result computeLayout() {
        int[] tabWidths = new int[Tab.values().length];
        for (Tab target : Tab.values()) {
            tabWidths[target.ordinal()] = font.width(tabLabel(target));
        }
        int preferred = 0;
        for (Component label :
                List.of(
                        text("start"),
                        text("stop"),
                        text("view.reset"),
                        text("view.center"),
                        text("object.copy"),
                        text("object.waypoint"),
                        text("survey.previous"),
                        text("survey.next"))) {
            preferred = Math.max(preferred, font.width(label));
        }
        // Two buttons share a row; a label plus button padding must fit in each half.
        preferred = Math.max(preferred * 2 + 24, 170);
        return StationLayout.compute(width, height, tabWidths, preferred, font.lineHeight);
    }

    private static String key(Tab tab) {
        return tab.name().toLowerCase(Locale.ROOT);
    }

    private static Component tabLabel(Tab tab) {
        return text("tab." + key(tab));
    }

    /** Places the widgets of the side column for this frame; hides what does not fit. */
    private void applyLayout() {
        Rect view = layout.view();
        clearMapButton.setPosition(view.right() - ClearMapButton.SIZE - 4, view.y() + 4);
        for (int i = 0; i < tabButtons.size(); i++) {
            Rect rect = layout.tabs().get(i);
            Button button = tabButtons.get(i);
            button.setRectangle(rect.width(), rect.height(), rect.x(), rect.y());
            button.active = tab.ordinal() != i;
        }
        Rect sidebar = layout.sidebar();
        sidebarContent = sidebar;
        int width = sidebar.width();
        int[] heights = heights(width);
        ColumnLayout.Result column = ColumnLayout.compute(sidebar, heights, GAP, sidebarScroll);
        if (column.maxScroll() > 0) {
            // Leave room for the scroll bar.
            width = Math.max(0, width - VerticalScrollbar.WIDTH - 1);
            sidebarContent = new Rect(sidebar.x(), sidebar.y(), width, sidebar.height());
            heights = heights(width);
            column = ColumnLayout.compute(sidebarContent, heights, GAP, sidebarScroll);
        }
        sidebarScroll = column.scroll();
        sidebarMaxScroll = column.maxScroll();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            entry.place(column.items().get(i), entry.shown() && column.visible()[i]);
        }
    }

    private VerticalScrollbar sidebarBar() {
        return VerticalScrollbar.forArea(layout.sidebar(), sidebarScroll, sidebarMaxScroll);
    }

    private int[] heights(int width) {
        int[] heights = new int[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            heights[i] = entry.shown() ? entry.height(width) : 0;
        }
        return heights;
    }

    // ------------------------------------------------------------------------------------------
    // State

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    /** The map holds every survey of the station, so clearing it asks first. */
    private void confirmClearMap() {
        if (minecraft == null) {
            return;
        }
        openingChild = true;
        minecraft.setScreen(
                new ConfirmScreen(
                        confirmed -> {
                            if (confirmed) {
                                click(SeismicStationMenu.BUTTON_CLEAR_MAP);
                                selectedObject = -1;
                            }
                            minecraft.setScreen(this);
                        },
                        text("view.clear.confirm.title"),
                        text("view.clear.confirm.message"),
                        text("view.clear"),
                        CommonComponents.GUI_CANCEL));
    }

    @Override
    public void removed() {
        super.removed();
        if (!openingChild) {
            SeismicClientData.clear();
            view.close();
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ClientLidarMap map = map();
        boolean changed = SeismicClientData.revision() != seenRevision;
        if (changed) {
            seenRevision = SeismicClientData.revision();
            onDataChanged();
        }
        if (changed || map != focusMap || map.objectVersion() != focusMapVersion) {
            refreshFocusOptions();
        }
        if (selected() == null) {
            selectedObject = -1;
        }
        updateWidgets();
    }

    private BlockPos station() {
        return menu.stationPos();
    }

    /** Where the station measures from; geometry is drawn around it, not around the block. */
    private BlockPos site() {
        return menu.site();
    }

    private ClientLidarMap map() {
        return LidarClientCache.map(station());
    }

    @Nullable
    private SeismicSurveyListPayload list() {
        return SeismicClientData.list(station());
    }

    @Nullable
    private SeismicSurveyMapPayload report() {
        SeismicSurveyMapPayload report = SeismicClientData.map(station());
        return report != null && report.surveyId() == selectedSurvey ? report : null;
    }

    @Nullable
    private LidarObject selected() {
        return map().object(selectedObject);
    }

    private void onDataChanged() {
        SeismicSurveyListPayload list = list();
        if (list == null || list.surveys().isEmpty()) {
            return;
        }
        int newest = list.surveys().getLast().id();
        boolean known = list.surveys().stream().anyMatch(entry -> entry.id() == selectedSurvey);
        if (!known || newest != newestSeen) {
            newestSeen = newest;
            selectSurvey(newest);
        }
    }

    private void selectSurvey(int surveyId) {
        selectedSurvey = surveyId;
        PacketDistributor.sendToServer(new SeismicStationRequestPayload(station(), surveyId));
    }

    private void stepSurvey(int direction) {
        SeismicSurveyListPayload list = list();
        if (list == null || list.surveys().isEmpty()) {
            return;
        }
        int index = Mth.clamp(surveyIndex(list) + direction, 0, list.surveys().size() - 1);
        selectSurvey(list.surveys().get(index).id());
    }

    private int surveyIndex(@Nullable SeismicSurveyListPayload list) {
        if (list == null) {
            return -1;
        }
        for (int i = 0; i < list.surveys().size(); i++) {
            if (list.surveys().get(i).id() == selectedSurvey) {
                return i;
            }
        }
        return -1;
    }

    /** Objects of the shown layers, most certain first: the order the step buttons walk. */
    private List<LidarObject> browsable() {
        List<LidarObject> objects = new ArrayList<>();
        LidarRenderer.Mode mode = displayMode();
        for (LidarObject object : map().objects()) {
            if (object.kind().cave() ? mode.caves() : mode.ores()) {
                objects.add(object);
            }
        }
        objects.sort(
                Comparator.comparingDouble((LidarObject o) -> -o.confidence())
                        .thenComparingInt(LidarObject::id));
        return objects;
    }

    private void stepObject(int direction) {
        List<LidarObject> objects = browsable();
        if (objects.isEmpty()) {
            return;
        }
        int index = -1;
        for (int i = 0; i < objects.size(); i++) {
            if (objects.get(i).id() == selectedObject) {
                index = i;
            }
        }
        index = index < 0 ? 0 : Math.floorMod(index + direction, objects.size());
        select(objects.get(index).id());
        view.focus(objects.get(index));
    }

    private void select(int objectId) {

        selectedObject = objectId;
        if (objectId >= 0) {
            tab = Tab.OBJECT;
            sidebarScroll = 0;
        }
    }

    private void centerOnSelection() {
        LidarObject object = selected();
        if (object != null) {
            view.focus(object);
        }
    }

    private void copySelection() {
        LidarObject object = selected();
        if (object != null) {
            LidarObjectActions.copy(object, columnMiddle());
        }
    }

    private void placeWaypoint() {
        LidarObject object = selected();
        if (object != null) {
            openingChild = true;
            LidarObjectActions.placeWaypoint(this, object, columnMiddle());
            if (minecraft != null && minecraft.screen == this) {
                openingChild = false;
            }
        }
    }

    private void switchTab(Tab target) {
        tab = target;
        sidebarScroll = 0;
    }

    private StationState stationState() {
        return StationState.byId(menu.value(SeismicStationMenu.DATA_STATE));
    }

    private int level() {
        return ScannerUpgrade.clamp(menu.value(SeismicStationMenu.DATA_LEVEL));
    }

    private int analyzer() {
        return CaveAnalyzer.clamp(menu.value(SeismicStationMenu.DATA_ANALYZER));
    }

    private List<SurveyPreset> presets() {
        return SurveyPreset.of(
                menu.value(SeismicStationMenu.DATA_DETAILED_RADIUS),
                menu.value(SeismicStationMenu.DATA_REGIONAL_RADIUS));
    }

    private void startSurvey() {
        Set<String> priorities = activeFocusOres();
        if (priorities.isEmpty()) {
            click(SeismicStationMenu.BUTTON_PRESET + presetSlider.index());
        } else {
            PacketDistributor.sendToServer(
                    new SeismicFocusPayload(
                            menu.containerId, presetSlider.index(), OreFocus.encode(priorities)));
        }
    }

    private void toggleFocusPopup() {
        if (orePopup.isOpen()) {
            orePopup.close();
        } else {
            orePopup.open(font, text("focus.search"), focusOptions, focusPopupBounds());
        }
        updateFocusButton();
    }

    private void toggleOre(String ore) {
        if (!focusOres.remove(ore)) {
            if (!eligibleFocusOres.contains(ore)) {
                return;
            }
            focusOres.add(ore);
        }
        onFocusChanged();
    }

    private void onFocusChanged() {
        SeismicClientData.setOreFocus(minecraft.level, menu.stationPos(), focusOres);
        refreshFocusOptions();
        updateWidgets();
    }

    private Set<String> activeFocusOres() {
        if (!ScannerUpgrade.namesOres(level()) || focusOres.isEmpty()) {
            return Set.of();
        }
        Set<String> active = new HashSet<>(focusOres);
        active.retainAll(eligibleFocusOres);
        return active;
    }

    private void refreshFocusOptions() {
        ClientLidarMap map = map();
        focusMap = map;
        focusMapVersion = map.objectVersion();
        Set<String> available = new HashSet<>(eligibleFocusOres);
        available.addAll(focusOres);
        SeismicSurveyListPayload list = list();
        if (list != null) {
            for (var row : list.ores()) {
                available.add(row.oreId());
            }
        }
        SeismicSurveyMapPayload report = report();
        if (report != null) {
            for (var target : report.targets()) {
                for (var candidate : target.candidates()) {
                    available.add(candidate.oreId());
                }
            }
        }
        for (var object : map.objects()) {
            for (var candidate : object.candidates()) {
                available.add(candidate.oreId());
            }
        }
        available.remove("");
        if (available.size() == focusOptions.size() && available.containsAll(focusOptions)) {
            return;
        }
        focusOptions =
                available.stream()
                        .sorted(
                                Comparator.comparing(
                                                (String ore) ->
                                                        SurveyText.blockName(ore).getString(),
                                                String.CASE_INSENSITIVE_ORDER)
                                        .thenComparing(Comparator.naturalOrder()))
                        .toList();
        orePopup.updateOptions(focusOptions);
    }

    private void updateFocusButton() {
        boolean available = ScannerUpgrade.namesOres(level());
        focusButton.active = available && !focusOptions.isEmpty();
        resetFocusButton.active = !focusOres.isEmpty();
        if (!focusButton.active) {
            orePopup.close();
        }
        Set<String> active = activeFocusOres();
        Component name =
                switch (active.size()) {
                    case 0 -> text("focus.all");
                    case 1 -> SurveyText.blockName(active.iterator().next());
                    default -> text("focus.count", active.size());
                };
        focusButton.setMessage(text("focus", name));
        String hint =
                !available
                        ? "focus.locked"
                        : focusOptions.isEmpty()
                                ? "focus.no_ores"
                                : active.size() < focusOres.size()
                                        ? "focus.saved_unavailable"
                                        : "focus.hint";
        if (!hint.equals(focusHintKey)) {
            focusHintKey = hint;
            focusButton.setTooltip(Tooltip.create(text(hint)));
        }
    }

    private Rect focusPopupBounds() {
        return orePopup.bounds(
                focusButton.getX(),
                focusButton.getY(),
                resetFocusButton.getRight(),
                focusButton.getBottom(),
                height,
                focusOptions.size());
    }

    private boolean focusPopupVisible() {
        return orePopup.isOpen() && focusButton.visible && focusButton.active;
    }

    private void updateWidgets() {
        if (startButton == null) {
            return;
        }
        boolean busy = stationState().surveying();
        clearMapButton.active = !busy && (map().sampleCount() > 0 || !map().objects().isEmpty());
        if (!Boolean.valueOf(busy).equals(clearMapBusy)) {
            clearMapBusy = busy;
            clearMapButton.setTooltip(
                    Tooltip.create(text(busy ? "view.clear.busy" : "view.clear.hint")));
        }
        startButton.active = !busy;
        stopButton.active = busy;
        presetSlider.active = !busy;
        presetSlider.refresh();
        updateFocusButton();
        modeButton.setMessage(text("display", text("display." + key(displayMode()))));
        qualityButton.setMessage(
                text(
                        "quality",
                        text("quality." + LidarQuality.current().name().toLowerCase(Locale.ROOT))));
        boolean hasObject = selected() != null;
        centerButton.active = hasObject;
        copyButton.active = hasObject;
        waypointButton.active = hasObject;
        boolean anyObject = !browsable().isEmpty();
        previousObjectButton.active = anyObject;
        nextObjectButton.active = anyObject;
        SeismicSurveyListPayload list = list();
        int count = list == null ? 0 : list.surveys().size();
        int index = surveyIndex(list);
        previousSurveyButton.active = count > 0 && index > 0;
        nextSurveyButton.active = count > 0 && index < count - 1;
    }

    private boolean hasCaveLayer() {
        return menu.value(SeismicStationMenu.DATA_ANALYZER) > 0
                || map().coverage().stream().anyMatch(LidarCoverage::cave);
    }

    private LidarRenderer.Mode displayMode() {
        return SeismicScanPresentation.displayMode(lastMode, hasCaveLayer());
    }

    private void cycleDisplayMode() {
        var mode = displayMode().next();
        // Keep the layer selector independent of ore sensitivity, but never offer an
        // empty cave-only layer on a station that cannot produce cave measurements.
        lastMode = mode == LidarRenderer.Mode.CAVES && !hasCaveLayer() ? mode.next() : mode;
        updateWidgets();
    }

    private static String key(LidarRenderer.Mode mode) {
        return mode.name().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------------------------------
    // Scan tab

    private List<Line> equipmentSummary() {
        return List.of(
                Line.of(text("level", level(), ScannerUpgrade.MAX_LEVEL), VanillaUi.TEXT_ACCENT),
                Line.of(
                        text("analyzer", analyzer(), CaveAnalyzer.MAX_LEVEL),
                        VanillaUi.TEXT_ACCENT));
    }

    private int baseTicks(SurveyMode mode) {
        return menu.value(
                mode == SurveyMode.REGIONAL
                        ? SeismicStationMenu.DATA_REGIONAL_TICKS
                        : SeismicStationMenu.DATA_DETAILED_TICKS);
    }

    private int maximumRadius(SurveyMode mode) {
        return menu.value(
                mode == SurveyMode.REGIONAL
                        ? SeismicStationMenu.DATA_REGIONAL_RADIUS
                        : SeismicStationMenu.DATA_DETAILED_RADIUS);
    }

    private List<Line> presetLines() {
        SurveyPreset preset = presets().get(presetSlider.index());
        int level = level();
        int analyzer = analyzer();
        int ticks =
                SurveyPreset.durationTicks(
                        baseTicks(preset.mode()),
                        preset.radius(),
                        maximumRadius(preset.mode()),
                        level);
        int startup = dev.world.geology.station.SeismicStationBlockEntity.START_TICKS;
        long cost =
                SurveyPreset.energyCost(
                        startup,
                        ticks,
                        menu.value(
                                preset.mode() == SurveyMode.REGIONAL
                                        ? SeismicStationMenu.DATA_REGIONAL_COST
                                        : SeismicStationMenu.DATA_DETAILED_COST));
        String activeSeconds = SurveyText.number(((long) ticks + startup) / 20.0D, 1);
        double cell = preset.cellSize(level);
        List<Line> lines = new ArrayList<>();
        lines.add(
                Line.of(
                        text(
                                preset.mode() == SurveyMode.REGIONAL
                                        ? "estimate.program_regional"
                                        : "estimate.program_detailed"),
                        VanillaUi.TEXT_ACCENT));
        lines.add(Line.of(text("estimate.radius", preset.radius()), VanillaUi.TEXT));
        lines.add(Line.of(text("estimate.cell", SurveyText.number(cell, 1)), VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "estimate.sensitivity",
                                Math.round(100.0D / SurveyPreset.areaNoiseFactor(preset.radius()))),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "estimate.accuracy",
                                SurveyText.number(
                                        cell * 0.5D * ScannerUpgrade.positionFactor(level), 1)),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                ScannerUpgrade.resolvesDepth(preset.mode(), level)
                                        ? "estimate.depth"
                                        : "estimate.no_depth"),
                        ScannerUpgrade.resolvesDepth(preset.mode(), level)
                                ? VanillaUi.TEXT
                                : VanillaUi.TEXT_WARNING));
        if (CaveAnalyzer.installed(analyzer)) {
            int caveRadius = CaveAnalyzer.radius(analyzer, preset.radius());
            lines.add(
                    Line.of(
                            text("estimate.caves", caveRadius, CaveAnalyzer.spacing(analyzer)),
                            VanillaUi.TEXT));
            double speed = CaveAnalyzer.sweepSpeed(analyzer);
            int analysis = (int) Math.round(ticks / speed) - ticks;
            lines.add(
                    Line.of(
                            analysis > 0
                                    ? text(
                                            "estimate.duration_caves",
                                            activeSeconds,
                                            SurveyText.number(analysis / 20.0D, 1))
                                    : text("estimate.duration", activeSeconds),
                            VanillaUi.TEXT));
        } else {
            lines.add(Line.of(text("estimate.no_caves"), VanillaUi.TEXT_DIM));
            lines.add(Line.of(text("estimate.duration", activeSeconds), VanillaUi.TEXT));
        }
        lines.add(Line.of(text("estimate.energy", SurveyText.integer(cost)), VanillaUi.TEXT));
        return lines;
    }

    private int pointRevision() {
        return (menu.value(SeismicStationMenu.DATA_POINT_REVISION_HIGH) << 16)
                | (menu.value(SeismicStationMenu.DATA_POINT_REVISION_LOW) & 0xFFFF);
    }

    private boolean pointsPending() {
        return map().revision() < pointRevision() || !view.pointsReady();
    }

    private double progressFraction() {
        double progress = menu.value(SeismicStationMenu.DATA_PROGRESS) / 1000.0D;
        return Mth.clamp(progress, 0.0D, pointsPending() ? 0.99D : 1.0D);
    }

    private Component progressLabel() {
        StationState state = stationState();
        if (menu.value(SeismicStationMenu.DATA_STATUS) == SeismicStationBlockEntity.STATUS_FINISHED
                && pointsPending()) {
            return text("view.buffering");
        }
        if (!state.surveying() && state != StationState.FINISHING) {
            return text("progress.idle");
        }
        return text("progress", Math.round(progressFraction() * 100.0D));
    }

    private double front(int field, int radius) {
        return SeismicStationMenu.decodeFront(menu.value(field), menu.value(radius));
    }

    private List<Line> frontLines() {
        StationState state = stationState();
        if (!state.surveying()) {
            return List.of();
        }
        List<Line> lines = new ArrayList<>();
        lines.add(
                Line.of(
                        text(
                                "front.pulse",
                                (int)
                                        front(
                                                SeismicStationMenu.DATA_FRONT,
                                                SeismicStationMenu.DATA_RADIUS),
                                menu.value(SeismicStationMenu.DATA_RADIUS)),
                        VanillaUi.TEXT));
        int caves = menu.value(SeismicStationMenu.DATA_CAVE_RADIUS);
        if (caves > 0) {
            lines.add(
                    Line.of(
                            text(
                                    "front.caves",
                                    (int)
                                            front(
                                                    SeismicStationMenu.DATA_CAVE_FRONT,
                                                    SeismicStationMenu.DATA_CAVE_RADIUS),
                                    caves),
                            VanillaUi.TEXT));
        }
        lines.add(
                Line.of(
                        text("stage." + state.name().toLowerCase(Locale.ROOT)),
                        VanillaUi.TEXT_DIM));
        return lines;
    }

    private Component energyLabel() {
        return text(
                "energy",
                SurveyText.integer(menu.value(SeismicStationMenu.DATA_ENERGY)),
                SurveyText.integer(menu.value(SeismicStationMenu.DATA_CAPACITY)));
    }

    private double energyFraction() {
        return menu.value(SeismicStationMenu.DATA_ENERGY)
                / (double) Math.max(1, menu.value(SeismicStationMenu.DATA_CAPACITY));
    }

    // ------------------------------------------------------------------------------------------
    // Object, log and equipment tabs

    private double columnMiddle() {
        double top = site().getY();
        double bottom = top - 64.0D;
        for (LidarCoverage c : map().coverage()) {
            bottom = Math.min(bottom, c.bottomY());
        }
        return (top + bottom) * 0.5D;
    }

    private List<Line> objectLines() {
        LidarObject object = selected();
        if (object == null) {
            List<Line> lines = new ArrayList<>();
            lines.add(Line.of(text("object.none"), VanillaUi.TEXT_DIM));
            lines.add(Line.of(text("object.count", browsable().size()), VanillaUi.TEXT_DIM));
            return lines;
        }
        long time =
                minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        long stale = menu.value(SeismicStationMenu.DATA_STALE_DAYS) * 24_000L;
        List<Line> lines = new ArrayList<>();
        for (LidarObjectActions.Line line :
                LidarObjectActions.describe(object, columnMiddle(), site().getY(), time, stale)) {
            lines.add(Line.of(line.text(), LidarObjectActions.color(line.style())));
        }
        return lines;
    }

    private List<Line> surveyLines() {
        SeismicSurveyListPayload list = list();
        int index = surveyIndex(list);
        if (list == null || index < 0) {
            return List.of(Line.of(text("survey.none"), VanillaUi.TEXT_DIM));
        }
        SeismicSurveyListPayload.Entry entry = list.surveys().get(index);
        List<Line> lines = new ArrayList<>();
        lines.add(
                Line.of(
                        text(
                                "survey.label",
                                index + 1,
                                list.surveys().size(),
                                text("mode." + SurveyMode.byId(entry.mode()).serializedName()),
                                entry.radius()),
                        VanillaUi.TEXT_ACCENT));
        lines.add(
                Line.of(
                        text(
                                "survey.where",
                                entry.centerX(),
                                entry.centerZ(),
                                SurveyText.number(entry.gameTime() / 24000.0D, 1)),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text("survey.level", entry.level(), ScannerUpgrade.MAX_LEVEL),
                        VanillaUi.TEXT));
        SeismicSurveyMapPayload report = report();
        if (report == null) {
            lines.add(Line.of(text("survey.loading"), VanillaUi.TEXT_DIM));
            return lines;
        }
        lines.add(
                Line.of(
                        text(
                                "survey.geophones",
                                Math.round(report.metric(SeismicSurveyMapPayload.METRIC_GEOPHONES)),
                                SurveyText.number(
                                        report.metric(SeismicSurveyMapPayload.METRIC_RECEIVERS),
                                        1)),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "survey.coverage",
                                SurveyText.percent(
                                        report.metric(SeismicSurveyMapPayload.METRIC_COVERAGE))),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "survey.quality",
                                SurveyText.percent(
                                        report.metric(SeismicSurveyMapPayload.METRIC_QUALITY))),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "survey.lateral",
                                SurveyText.number(
                                        report.metric(SeismicSurveyMapPayload.METRIC_LATERAL), 1)),
                        VanillaUi.TEXT));
        lines.add(
                Line.of(
                        text(
                                "survey.depth_error",
                                SurveyText.percent(
                                        report.metric(SeismicSurveyMapPayload.METRIC_DEPTH_ERROR))),
                        VanillaUi.TEXT));
        Set<String> reportFocus = OreFocus.decode(report.focusOre());
        if (!reportFocus.isEmpty()) {
            lines.add(
                    Line.of(
                            text(
                                    "focus",
                                    reportFocus.size() == 1
                                            ? SurveyText.blockName(reportFocus.iterator().next())
                                            : text("focus.count", reportFocus.size())),
                            VanillaUi.TEXT_ACCENT));
            if (report.targets().stream()
                    .flatMap(target -> target.candidates().stream())
                    .noneMatch(candidate -> reportFocus.contains(candidate.oreId()))) {
                lines.add(Line.of(text("focus.none"), VanillaUi.TEXT_DIM));
            }
            int leads = 0;
            for (SeismicSurveyMapPayload.Target target : report.targets()) {
                var lead =
                        target.candidates().stream()
                                .filter(candidate -> reportFocus.contains(candidate.oreId()))
                                .max(
                                        Comparator.comparingDouble(
                                                SeismicSurveyMapPayload.Candidate::probability))
                                .orElse(null);
                if (lead == null) {
                    continue;
                }
                if (leads++ == 5) break;
                double probability = lead.probability();
                String percent =
                        probability > 0.0D && probability < 0.001D
                                ? "<" + SurveyText.number(0.1D, 1)
                                : "в‰€" + SurveyText.number(probability * 100.0D, 1);
                int x = Math.round(target.x());
                int z = Math.round(target.z());
                lines.add(
                        Line.of(
                                target.depthKnown()
                                        ? text("focus.lead", percent, x, Math.round(target.y()), z)
                                        : text("focus.lead_surface", percent, x, z),
                                VanillaUi.TEXT));
                if (reportFocus.size() > 1) {
                    Line line = lines.removeLast();
                    lines.add(
                            Line.of(
                                    SurveyText.blockName(lead.oreId())
                                            .copy()
                                            .append(": ")
                                            .append(line.text()),
                                    VanillaUi.TEXT));
                }
            }
        }
        lines.add(
                Line.of(
                        text(
                                "survey.targets",
                                report.targets().size(),
                                SurveyText.number(
                                        report.metric(SeismicSurveyMapPayload.METRIC_PEAK), 1)),
                        VanillaUi.TEXT));
        return lines;
    }

    private List<Line> scannerLines() {
        int level = level();
        List<Line> lines = new ArrayList<>();
        lines.add(Line.of(text("level", level, ScannerUpgrade.MAX_LEVEL), VanillaUi.TEXT_ACCENT));
        if (level == 0) {
            lines.add(Line.of(text("level.none"), VanillaUi.TEXT_DIM));
        } else {
            MutableComponent improvements = Component.empty();
            for (int i = 1; i <= level; i++) {
                if (i > 1) {
                    improvements.append(", ");
                }
                improvements.append(UpgradeModuleItem.improvementName(i));
            }
            lines.add(Line.of(text("level.improvements", improvements), VanillaUi.TEXT));
        }
        if (level < ScannerUpgrade.MAX_LEVEL) {
            lines.add(
                    Line.of(
                            text("level.next", UpgradeModuleItem.improvementName(level + 1)),
                            VanillaUi.TEXT_DIM));
        }
        return lines;
    }

    private List<Line> analyzerLines() {
        int analyzer = analyzer();
        List<Line> lines = new ArrayList<>();
        lines.add(
                Line.of(text("analyzer", analyzer, CaveAnalyzer.MAX_LEVEL), VanillaUi.TEXT_ACCENT));
        if (!CaveAnalyzer.installed(analyzer)) {
            lines.add(Line.of(text("analyzer.none"), VanillaUi.TEXT_DIM));
        } else {
            lines.add(Line.of(analyzerEffects(analyzer), VanillaUi.TEXT));
        }
        if (analyzer < CaveAnalyzer.MAX_LEVEL) {
            lines.add(
                    Line.of(
                            text("analyzer.next", analyzerEffects(analyzer + 1)),
                            VanillaUi.TEXT_DIM));
        }
        return lines;
    }

    private static Component analyzerEffects(int level) {
        int step = CaveAnalyzer.confirmStep(level);
        return text(
                "analyzer.effects",
                CaveAnalyzer.spacing(level),
                CaveAnalyzer.radius(level, Integer.MAX_VALUE),
                SurveyText.number(CaveAnalyzer.jitter(level), 1),
                step <= 0 ? text("analyzer.links.unchecked") : text("analyzer.links.step", step));
    }

    private List<Line> oreTableLines() {
        SeismicSurveyListPayload list = list();
        List<Line> lines = new ArrayList<>();
        lines.add(Line.of(text("ores.title"), VanillaUi.TEXT_ACCENT));
        if (list == null || list.ores().isEmpty()) {
            lines.add(Line.of(text("ores.none"), VanillaUi.TEXT_DIM));
            return lines;
        }
        lines.add(Line.of(text("ores.legend"), VanillaUi.TEXT_DIM));
        List<SeismicSurveyListPayload.OreRow> rows = new ArrayList<>(list.ores());
        rows.sort(Comparator.comparingDouble(row -> -row.prevalence()));
        for (SeismicSurveyListPayload.OreRow row : rows) {
            lines.add(
                    Line.of(
                            text(
                                    "ores.row",
                                    SurveyText.blockName(row.oreId()),
                                    SurveyText.category(row.category()),
                                    SurveyText.number(row.prevalence() * 100.0D, 1),
                                    row.generationKnown()
                                            ? text("ores.heights", row.minY(), row.maxY())
                                            : text("ores.heights_unknown"),
                                    level() >= 1
                                            ? SurveyText.percent(row.identification())
                                            : text("ores.class_only"),
                                    SurveyText.percent(row.identificationMax())),
                            VanillaUi.TEXT));
        }
        return lines;
    }

    // ------------------------------------------------------------------------------------------
    // Rendering

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        applyLayout();
        VanillaUi.panel(graphics, layout.panel());
        Rect title = layout.title();
        if (title.width() > 8) {
            graphics.drawString(
                    font,
                    TextFit.ellipsize(this.title.getString(), title.width() - 2, measure),
                    title.x() + 2,
                    title.y() + (title.height() - font.lineHeight) / 2 + 1,
                    VanillaUi.TEXT,
                    false);
        }
        Rect viewRect = layout.view();
        VanillaUi.inset(graphics, viewRect, VIEW_BACKGROUND);
        renderView(graphics, viewRect);
        Rect clip = sidebarContent;
        graphics.enableScissor(clip.x(), clip.y(), clip.right(), clip.bottom());
        try {
            for (Entry entry : entries) {
                entry.render(graphics);
            }
            for (AbstractWidget widget : sidebarWidgets) {
                widget.render(graphics, mouseX, mouseY, partialTick);
            }
        } finally {
            graphics.disableScissor();
        }
        if (sidebarMaxScroll > 0) {
            VerticalScrollbar bar = sidebarBar();
            VanillaUi.inset(graphics, bar.track(), 0xFF8B8B8B);
            Rect thumb = bar.thumb();
            graphics.fill(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(), 0xFFE0E0E0);
        }
        renderStatus(graphics, mouseX, mouseY);
    }

    private void renderView(GuiGraphics graphics, Rect rect) {
        ClientLidarMap map = map();
        double radius =
                SeismicScanPresentation.frameRadius(
                        menu.value(SeismicStationMenu.DATA_RADIUS),
                        site().getX() + 0.5D,
                        site().getZ() + 0.5D,
                        map.coverage());
        double top = site().getY() + 24.0D;
        // The current survey's first deep returns exist before its coverage record arrives.
        double bottom =
                minecraft != null && minecraft.level != null
                        ? Math.min(site().getY() - 1.0D, minecraft.level.getMinBuildHeight() + 5.0D)
                        : site().getY() - 64.0D;
        view.scene(radius, top, bottom);
        StationState state = stationState();
        LidarView.Fronts fronts =
                state.surveying()
                        ? new LidarView.Fronts(
                                front(
                                        SeismicStationMenu.DATA_FRONT,
                                        SeismicStationMenu.DATA_RADIUS),
                                front(
                                        SeismicStationMenu.DATA_CAVE_FRONT,
                                        SeismicStationMenu.DATA_CAVE_RADIUS),
                                menu.value(SeismicStationMenu.DATA_RADIUS),
                                menu.value(SeismicStationMenu.DATA_CAVE_RADIUS))
                        : LidarView.Fronts.NONE;
        view.render(
                graphics,
                font,
                rect,
                map,
                displayMode(),
                fronts,
                marks(radius),
                selected() == null ? -1 : selectedObject,
                null,
                pointRevision());
        boolean empty = map.objects().isEmpty() && map.sampleCount() == 0;
        if (empty) {
            Component hint =
                    text(
                            state.surveying() || !view.pointsReady()
                                    ? "view.waiting"
                                    : !map.coverage().isEmpty() ? "view.no_echoes" : "view.empty");
            List<String> parts = TextFit.wrap(hint.getString(), rect.width() - 16, measure);
            int lineHeight = font.lineHeight + 2;
            int y = rect.centerY() - parts.size() * lineHeight / 2;
            for (String part : parts) {
                graphics.drawString(
                        font, part, rect.centerX() - font.width(part) / 2, y, 0xFFB0BCCC, true);
                y += lineHeight;
            }
        }
    }

    private List<LidarView.Mark> marks() {
        return marks(
                SeismicScanPresentation.frameRadius(
                        menu.value(SeismicStationMenu.DATA_RADIUS),
                        site().getX() + 0.5D,
                        site().getZ() + 0.5D,
                        map().coverage()));
    }

    /** Physical equipment is only charted once the player has seen it. */
    private List<LidarView.Mark> marks(double radius) {
        List<LidarView.Mark> marks = new ArrayList<>();
        if (minecraft == null || minecraft.level == null) return marks;
        var dimension = minecraft.level.dimension().location();
        List<SeismicMapPoint> seen = OreMapMarkers.machines(dimension);
        for (SeismicMapPoint point : seen) {
            double dx = point.mapX() - site().getX() - 0.5D;
            double dz = point.mapZ() - site().getZ() - 0.5D;
            if (dx * dx + dz * dz <= radius * radius) {
                marks.add(
                        new LidarView.Mark(
                                point.mapX(),
                                point.center().getY() + 0.5D,
                                point.mapZ(),
                                0xFF000000 | point.kind().rgb(),
                                4,
                                true));
            }
        }
        SeismicSurveyListPayload list = list();
        if (list == null) return marks;
        for (SeismicSurveyListPayload.Hole hole : list.boreholes()) {
            if (seen.stream()
                    .noneMatch(
                            p ->
                                    p.kind() == SeismicMapPoint.Kind.DIRECTIONAL
                                            && p.center().equals(hole.top()))) continue;
            for (int y = hole.top().getY(); y >= hole.bottomY(); y -= 3) {
                boolean ore =
                        hole.ore().isPresent() && y <= hole.oreTopY() && y >= hole.oreBottomY();
                marks.add(
                        new LidarView.Mark(
                                hole.top().getX() + 0.5D,
                                y,
                                hole.top().getZ() + 0.5D,
                                ore ? 0xFFFFC23A : 0x90B0B0B0,
                                ore ? 3 : 2));
            }
        }
        return marks;
    }

    private void renderStatus(GuiGraphics graphics, int mouseX, int mouseY) {
        Rect status = layout.status();
        Component left;
        if (layout.view().contains(mouseX, mouseY)) {
            left = text("status.controls");
        } else {
            left = statusText();
        }
        Component right = text("status.points", view.points(), map().objects().size());
        int rightWidth = font.width(right);
        int y = status.y() + (status.height() - font.lineHeight) / 2 + 1;
        boolean roomForRight = status.width() - rightWidth - 8 > 80;
        int leftWidth = roomForRight ? status.width() - rightWidth - 12 : status.width() - 4;
        graphics.drawString(
                font,
                TextFit.ellipsize(left.getString(), leftWidth, measure),
                status.x() + 2,
                y,
                VanillaUi.TEXT,
                false);
        if (roomForRight) {
            graphics.drawString(
                    font, right, status.right() - rightWidth - 2, y, VanillaUi.TEXT_DIM, false);
        }
    }

    private Component statusText() {
        int status = menu.value(SeismicStationMenu.DATA_STATUS);
        StationState state = stationState();
        if (state == StationState.NO_POWER) {
            return text("status.no_power");
        }
        if (state.surveying()) {
            return text("status.surveying", Math.round(progressFraction() * 100.0D));
        }
        return switch (status) {
            case 1 -> text(pointsPending() ? "view.buffering" : "status.finished");
            case 2 -> text("status.failed");
            case 3 -> text("status.cancelled");
            case SeismicStationBlockEntity.STATUS_MOVED -> text("status.moved");
            default -> text("status.idle");
        };
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // A popup must be drawn after container items/tooltips and take priority over their hover.
        boolean popup = focusPopupVisible();
        super.render(graphics, popup ? -10000 : mouseX, popup ? -10000 : mouseY, partialTick);
        if (focusPopupVisible()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 400);
            orePopup.render(
                    graphics,
                    font,
                    measure,
                    focusPopupBounds(),
                    focusOres,
                    eligibleFocusOres,
                    text("focus.no_matches"),
                    mouseX,
                    mouseY,
                    partialTick);
            graphics.pose().popPose();
        } else {
            renderTooltip(graphics, mouseX, mouseY);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (focusPopupVisible()) {
            Rect bounds = focusPopupBounds();
            if (bounds.contains(mouseX, mouseY)) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    orePopup.click(bounds, mouseX, mouseY, button, this::toggleOre);
                }
            } else if (resetFocusButton.isMouseOver(mouseX, mouseY)) {
                resetFocusButton.mouseClicked(mouseX, mouseY, button);
            } else {
                orePopup.close();
                updateFocusButton();
            }
            popupMouseButton = button;
            return true;
        }
        if (sidebarMaxScroll > 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            VerticalScrollbar bar = sidebarBar();
            if (bar.track().contains(mouseX, mouseY)) {
                sidebarDragOffset =
                        bar.thumb().contains(mouseX, mouseY)
                                ? mouseY - bar.thumb().y()
                                : bar.thumb().height() / 2.0D;
                sidebarScroll = bar.scrollAt(mouseY - sidebarDragOffset);
                applyLayout();
                return true;
            }
        }
        // The container screen treats any click on its panel as a slot click; the view sits on
        // the panel, so it goes first, after the one button drawn over it. A click on that button
        // while it is inactive must not reach the view either.
        if (clearMapButton.visible
                && mouseX >= clearMapButton.getX()
                && mouseX < clearMapButton.getRight()
                && mouseY >= clearMapButton.getY()
                && mouseY < clearMapButton.getBottom()) {
            clearMapButton.mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (view.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        // Partially clipped buttons are interactive only in the portion actually drawn.
        if (!sidebarContent.contains(mouseX, mouseY)) {
            List<AbstractWidget> clipped = new ArrayList<>();
            for (AbstractWidget widget : sidebarWidgets) {
                if (widget.isMouseOver(mouseX, mouseY)) {
                    widget.visible = false;
                    clipped.add(widget);
                }
            }
            try {
                return super.mouseClicked(mouseX, mouseY, button);
            } finally {
                clipped.forEach(widget -> widget.visible = true);
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(
            double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (popupMouseButton == button) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && sidebarDragOffset >= 0.0D) {
            sidebarScroll = sidebarBar().scrollAt(mouseY - sidebarDragOffset);
            applyLayout();
            return true;
        }
        if (view.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (popupMouseButton == button) {
            popupMouseButton = -1;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && sidebarDragOffset >= 0.0D) {
            sidebarDragOffset = -1;
            return true;
        }
        int picked = view.mouseReleased(mouseX, mouseY, button);
        if (picked != Integer.MIN_VALUE) {
            if (picked >= 0) {
                select(picked);
            } else {
                selectedObject = -1;
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (focusPopupVisible()) {
            Rect bounds = focusPopupBounds();
            if (bounds.contains(mouseX, mouseY) && scrollY != 0.0D) {
                orePopup.scroll(bounds, scrollY);
            }
            return true;
        }
        if (view.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (layout.sidebar().contains(mouseX, mouseY) && sidebarMaxScroll > 0) {
            sidebarScroll =
                    Mth.clamp(
                            sidebarScroll - (int) Math.round(scrollY * 12.0D), 0, sidebarMaxScroll);
            applyLayout();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (focusPopupVisible()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_TAB) {
                orePopup.close();
                updateFocusButton();
                return keyCode == GLFW.GLFW_KEY_ESCAPE
                        || super.keyPressed(keyCode, scanCode, modifiers);
            }
            orePopup.key(focusPopupBounds(), keyCode, scanCode, modifiers, this::toggleOre);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (focusPopupVisible()) {
            orePopup.charTyped(character, modifiers);
            return true;
        }
        return super.charTyped(character, modifiers);
    }

    private static Component text(String key, Object... args) {
        return SurveyText.text(key, args);
    }

    // ------------------------------------------------------------------------------------------
    // Side column entries

    private record Line(Component text, int color) {
        static Line of(Component text, int color) {
            return new Line(text, color);
        }
    }

    private interface Entry {
        boolean shown();

        int height(int width);

        void place(Rect rect, boolean visible);

        void render(GuiGraphics graphics);
    }

    private final class TextEntry implements Entry {
        private final Supplier<List<Line>> lines;
        private final BooleanSupplier condition;
        private Rect rect = Rect.EMPTY;
        private boolean visible;

        private TextEntry(Supplier<List<Line>> lines, BooleanSupplier condition) {
            this.lines = lines;
            this.condition = condition;
        }

        @Override
        public boolean shown() {
            return condition.getAsBoolean() && !lines.get().isEmpty();
        }

        @Override
        public int height(int width) {
            int count = 0;
            for (Line line : lines.get()) {
                count += TextFit.wrap(line.text().getString(), width - 2, measure).size();
            }
            return count * (font.lineHeight + 1);
        }

        @Override
        public void place(Rect rect, boolean visible) {
            this.rect = rect;
            this.visible = visible;
        }

        @Override
        public void render(GuiGraphics graphics) {
            if (!visible) {
                return;
            }
            int y = rect.y();
            for (Line line : lines.get()) {
                for (String part :
                        TextFit.wrap(line.text().getString(), rect.width() - 2, measure)) {
                    if (y >= sidebarContent.bottom()) {
                        return;
                    }
                    if (y + font.lineHeight > sidebarContent.y()) {
                        graphics.drawString(font, part, rect.x() + 1, y, line.color(), false);
                    }
                    y += font.lineHeight + 1;
                }
            }
        }
    }

    private final class OreControlButton extends Button {
        private static final String[] RESET = {
            "...###...",
            "..#...#.#",
            ".#.....##",
            ".#....###",
            ".#.......",
            "..#...#..",
            "...###..."
        };
        private final boolean reset;

        private OreControlButton(Component label, Component hint, boolean reset, Runnable action) {
            super(0, 0, 10, BUTTON_HEIGHT, label, button -> action.run(), DEFAULT_NARRATION);
            setTooltip(Tooltip.create(hint));
            this.reset = reset;
        }

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            int cy = getY() + getHeight() / 2;
            if (reset) {
                int left = getX() + (getWidth() - RESET[0].length()) / 2;
                for (int row = 0; row < RESET.length; row++) {
                    for (int col = 0; col < RESET[row].length(); col++) {
                        if (RESET[row].charAt(col) == '#') {
                            int x = left + col;
                            int y = cy - 3 + row;
                            graphics.fill(x, y, x + 1, y + 1, color);
                        }
                    }
                }
                return;
            }
            String label =
                    TextFit.ellipsize(
                            getMessage().getString(), Math.max(1, getWidth() - 27), measure);
            graphics.drawCenteredString(
                    font, label, getX() + (getWidth() - 12) / 2, cy - font.lineHeight / 2, color);
            int cx = getRight() - 9;
            for (int step = 0; step < 4; step++) {
                if (orePopup.isOpen()) {
                    int y = cy - 2 + step;
                    graphics.fill(cx - 3 + step, y, cx + 4 - step, y + 1, color);
                } else {
                    int x = cx - 2 + step;
                    graphics.fill(x, cy - step, x + 1, cy + step + 1, color);
                }
            }
        }
    }

    private final class FocusEntry implements Entry {
        private final BooleanSupplier condition;

        private FocusEntry(BooleanSupplier condition) {
            this.condition = condition;
        }

        @Override
        public boolean shown() {
            return condition.getAsBoolean();
        }

        @Override
        public int height(int width) {
            return BUTTON_HEIGHT;
        }

        @Override
        public void place(Rect rect, boolean visible) {
            focusButton.visible = visible;
            resetFocusButton.visible = visible;
            if (!visible) {
                orePopup.close();
            }
            int width = Math.max(0, rect.width() - GAP - BUTTON_HEIGHT);
            focusButton.setRectangle(width, BUTTON_HEIGHT, rect.x(), rect.y());
            resetFocusButton.setRectangle(
                    BUTTON_HEIGHT, BUTTON_HEIGHT, rect.x() + width + GAP, rect.y());
        }

        @Override
        public void render(GuiGraphics graphics) {}
    }

    private static final class WidgetEntry implements Entry {
        private final AbstractWidget widget;
        private final BooleanSupplier condition;

        private WidgetEntry(AbstractWidget widget, BooleanSupplier condition) {
            this.widget = widget;
            this.condition = condition;
        }

        @Override
        public boolean shown() {
            return condition.getAsBoolean();
        }

        @Override
        public int height(int width) {
            return BUTTON_HEIGHT;
        }

        @Override
        public void place(Rect rect, boolean visible) {
            widget.visible = visible;
            widget.setRectangle(rect.width(), BUTTON_HEIGHT, rect.x(), rect.y());
        }

        @Override
        public void render(GuiGraphics graphics) {}
    }

    private final class RowEntry implements Entry {
        private final AbstractWidget first;
        private final AbstractWidget second;
        private final BooleanSupplier condition;

        private RowEntry(AbstractWidget first, AbstractWidget second, BooleanSupplier condition) {
            this.first = first;
            this.second = second;
            this.condition = condition;
        }

        /** Two labels too wide for half the column each go on separate rows. */
        private boolean stacked(int width) {
            int half = (width - GAP) / 2;
            return font.width(first.getMessage()) + 8 > half
                    || font.width(second.getMessage()) + 8 > half;
        }

        @Override
        public boolean shown() {
            return condition.getAsBoolean();
        }

        @Override
        public int height(int width) {
            return stacked(width) ? BUTTON_HEIGHT * 2 + GAP : BUTTON_HEIGHT;
        }

        @Override
        public void place(Rect rect, boolean visible) {
            first.visible = visible;
            second.visible = visible;
            if (stacked(rect.width())) {
                first.setRectangle(rect.width(), BUTTON_HEIGHT, rect.x(), rect.y());
                Rect lower =
                        new Rect(
                                rect.x(),
                                rect.y() + BUTTON_HEIGHT + GAP,
                                rect.width(),
                                BUTTON_HEIGHT);
                second.setRectangle(lower.width(), lower.height(), lower.x(), lower.y());
                first.visible = visible && sidebarContent.overlaps(rect.withHeight(BUTTON_HEIGHT));
                second.visible = visible && sidebarContent.overlaps(lower);
                return;
            }
            List<Rect> cells = ColumnLayout.row(rect.withHeight(BUTTON_HEIGHT), 2, GAP);
            first.setRectangle(cells.get(0).width(), BUTTON_HEIGHT, cells.get(0).x(), rect.y());
            second.setRectangle(cells.get(1).width(), BUTTON_HEIGHT, cells.get(1).x(), rect.y());
        }

        @Override
        public void render(GuiGraphics graphics) {}
    }

    private final class BarEntry implements Entry {
        private final Supplier<Component> label;
        private final Supplier<Double> fraction;
        private final int color;
        private final BooleanSupplier condition;
        private Rect rect = Rect.EMPTY;
        private boolean visible;

        private BarEntry(
                Supplier<Component> label,
                Supplier<Double> fraction,
                int color,
                BooleanSupplier condition) {
            this.label = label;
            this.fraction = fraction;
            this.color = color;
            this.condition = condition;
        }

        @Override
        public boolean shown() {
            return condition.getAsBoolean();
        }

        @Override
        public int height(int width) {
            return font.lineHeight + 8;
        }

        @Override
        public void place(Rect rect, boolean visible) {
            this.rect = rect;
            this.visible = visible;
        }

        @Override
        public void render(GuiGraphics graphics) {
            if (!visible) {
                return;
            }
            graphics.drawString(
                    font,
                    TextFit.ellipsize(label.get().getString(), rect.width() - 2, measure),
                    rect.x() + 1,
                    rect.y(),
                    VanillaUi.TEXT,
                    false);
            VanillaUi.bar(
                    graphics,
                    new Rect(rect.x() + 1, rect.y() + font.lineHeight + 2, rect.width() - 2, 4),
                    fraction.get(),
                    color);
        }
    }

    /** Increasing the slider trades coverage for finer sampled map cells. */
    private final class PresetSlider extends AbstractSliderButton {
        private PresetSlider() {
            super(
                    0,
                    0,
                    10,
                    BUTTON_HEIGHT,
                    Component.empty(),
                    SurveyPreset.sliderPosition(lastPreset));
            updateMessage();
        }

        int index() {
            return SurveyPreset.fromSlider(value);
        }

        /** Re-reads radii that change with the scanner level. */
        void refresh() {
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (menu == null) {
                return;
            }
            List<SurveyPreset> presets = presets();
            SurveyPreset preset = presets.get(Math.min(index(), presets.size() - 1));
            setMessage(text("preset.slider", text("preset.name." + index())));
            setTooltip(
                    Tooltip.create(
                            text(
                                    "preset.hint",
                                    preset.radius(),
                                    SurveyText.number(preset.cellSize(level()), 1))));
        }

        @Override
        protected void applyValue() {
            lastPreset = index();
            value = SurveyPreset.sliderPosition(lastPreset);
        }
    }
}
