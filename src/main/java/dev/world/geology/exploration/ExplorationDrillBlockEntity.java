package dev.world.geology.exploration;

import dev.config.SeismicSurveyConfig;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.registry.ModDataComponents;
import dev.registry.ModSounds;
import dev.world.block.entity.drill.EnergyBuffer;
import dev.world.geology.CaveAnalyzer;
import dev.world.geology.NaturalGeology;
import dev.world.geology.RockPhysics;
import dev.world.geology.ScannerUpgrade;
import dev.world.geology.SeedHash;
import dev.world.geology.SurveySite;
import dev.world.geology.UpgradeModuleItem;
import dev.world.geology.lidar.LidarMap;
import dev.world.geology.ore.OreIdentification;
import dev.world.geology.ore.OreSignatureTable;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Precision seismic receiver; keeps the old block entity ID for world compatibility. */
public final class ExplorationDrillBlockEntity extends BlockEntity
        implements UpgradeModuleItem.Upgradeable {
    private static final long ANALYSIS_SALT = 0x534549534D4943L;
    public static final double MOVE_TOLERANCE = 1.5D;

    public static final int STATE_IDLE = 0;
    public static final int STATE_DRILLING = 1;
    public static final int STATE_DONE = 2;
    public static final int STATE_NO_POWER = 3;
    public static final int STATE_BLOCKED = 4;

    private final EnergyBuffer energy;
    private PrecisionSurveyReport lastReport;
    private int state = STATE_IDLE;
    private boolean waitingForGround;
    private ExplorationDrillDiagnostic endReason = ExplorationDrillDiagnostic.UNKNOWN_END;
    private BlockPos hole;
    private int topY;
    private int cursorY;
    private int progress;
    private final List<Band> bands = new ArrayList<>();
    private Direction surveyRear = Direction.NORTH;
    private int surveyScanner;
    private int surveyAnalyzer;
    private int cavityContacts;
    private boolean truncated;
    private static final int WINDUP_EVENT = 13;
    private long nextPulseTick;
    private long impactTick = -1;
    private long visualStroke = Long.MIN_VALUE;

    public long visualStroke() {
        return visualStroke;
    }

    @Override
    public boolean triggerEvent(int eventId, int parameter) {
        if (eventId != WINDUP_EVENT) {
            return super.triggerEvent(eventId, parameter);
        }
        if (level != null && level.isClientSide) {
            visualStroke = level.getGameTime();
        }
        return true;
    }

    private record Band(ResourceLocation ore, int top, int bottom, int contacts) {}

    private final BoreholeLidar lidar = new BoreholeLidar();

    public ExplorationDrillBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.EXPLORATION_DRILL.get(), pos, blockState);
        int capacity;
        try {
            capacity = SeismicSurveyConfig.DRILL_ENERGY_CAPACITY.get();
        } catch (IllegalStateException notLoaded) {
            capacity = 64_000;
        }
        this.energy = new EnergyBuffer(capacity, capacity, this::setChanged);
        lidar.onChange(this::setChanged);
    }

    /** The 3D log of the current or last borehole. */
    public LidarMap lidarMap() {
        return lidar.map();
    }

    public IEnergyStorage energyStorage() {
        return energy;
    }

    public PrecisionSurveyReport lastReport() {
        return lastReport;
    }

    public int state() {
        // Old saves may retain BLOCKED because a physical sample was left in the output.
        if (state == STATE_BLOCKED) return hole == null ? STATE_IDLE : STATE_DONE;
        return state;
    }

    public boolean hasBorehole() {
        return hole != null;
    }

    public Direction surveyRear() {
        return surveyRear;
    }

    public int blockProgress() {
        return progress;
    }

    public int ticksPerBlock() {
        return SeismicSurveyConfig.DRILL_TICKS_PER_BLOCK.get();
    }

    public int energyPerTick() {
        return SeismicSurveyConfig.DRILL_ENERGY_PER_TICK.get();
    }

    public ExplorationDrillDiagnostic diagnostic() {
        return switch (state()) {
            case STATE_DRILLING, STATE_NO_POWER ->
                    waitingForGround
                            ? ExplorationDrillDiagnostic.WAIT_CHUNK
                            : state == STATE_NO_POWER
                                    ? ExplorationDrillDiagnostic.WAIT_ENERGY
                                    : ExplorationDrillDiagnostic.RUNNING;
            case STATE_DONE, STATE_BLOCKED -> endReason;
            default -> ExplorationDrillDiagnostic.READY;
        };
    }

    public int energyStored() {
        return energy.getEnergyStored();
    }

    public int energyCapacity() {
        return energy.getMaxEnergyStored();
    }

    public int topY() {
        return topY;
    }

    /** Ground reference of the current or last scan, including on movable sublevels. */
    public BlockPos hole() {
        return hole == null ? worldPosition : hole;
    }

    /** Where the drill bores now: its hole while drilling or holding a result. */
    public BlockPos currentHole() {
        if (hole != null || level == null) {
            return hole();
        }
        return SurveySite.of(level, worldPosition);
    }

    public int cursorY() {
        return cursorY;
    }

    @Override
    public int scannerLevel() {
        BlockState current = getBlockState();
        return current.hasProperty(ExplorationDrillBlock.LEVEL)
                ? current.getValue(ExplorationDrillBlock.LEVEL)
                : 0;
    }

    @Override
    public boolean raiseScannerLevel() {
        int current = scannerLevel();
        if (current >= ScannerUpgrade.MAX_LEVEL || level == null) {
            return false;
        }
        level.setBlock(
                worldPosition,
                getBlockState().setValue(ExplorationDrillBlock.LEVEL, current + 1),
                3);
        syncPartAppearance();
        setChanged();
        return true;
    }

    @Override
    public int analyzerLevel() {
        BlockState current = getBlockState();
        return current.hasProperty(ExplorationDrillBlock.ANALYZER)
                ? current.getValue(ExplorationDrillBlock.ANALYZER)
                : 0;
    }

    @Override
    public boolean raiseAnalyzerLevel() {
        int current = analyzerLevel();
        if (current >= CaveAnalyzer.MAX_LEVEL || level == null) {
            return false;
        }
        level.setBlock(
                worldPosition,
                getBlockState().setValue(ExplorationDrillBlock.ANALYZER, current + 1),
                3);
        syncPartAppearance();
        setChanged();
        return true;
    }

    public int bottomLimit() {
        if (level == null) {
            return topY;
        }
        return Math.max(level.getMinBuildHeight(), topY - maxDepth());
    }

    private static int maxDepth() {
        try {
            return SeismicSurveyConfig.DRILL_MAX_DEPTH.get();
        } catch (IllegalStateException notLoaded) {
            return 256;
        }
    }

    /** Start a focused scan; the previous completed report stays readable. */
    public boolean start() {
        if (!(level instanceof ServerLevel)
                || state == STATE_DRILLING
                || state == STATE_NO_POWER
                || !ExplorationDrillBlock.usable(level, worldPosition, getBlockState()))
            return false;
        hole = SurveySite.of(level, worldPosition);
        waitingForGround = false;
        endReason = ExplorationDrillDiagnostic.UNKNOWN_END;
        topY = hole.getY() - 1;
        cursorY = topY;
        progress = 0;
        bands.clear();
        surveyRear = getBlockState().getValue(ExplorationDrillBlock.FACING);
        surveyScanner = scannerLevel();
        surveyAnalyzer = analyzerLevel();
        cavityContacts = 0;
        truncated = false;
        nextPulseTick = level.getGameTime();
        impactTick = -1;
        lidar.start();
        state = STATE_DRILLING;
        sync();
        return true;
    }

    public void stop() {
        if (level instanceof ServerLevel serverLevel
                && (state == STATE_DRILLING || state == STATE_NO_POWER)) {
            finish(serverLevel, ExplorationDrillDiagnostic.STOPPED);
        }
    }

    public static void serverTick(
            Level level, BlockPos pos, BlockState blockState, ExplorationDrillBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (be.state != STATE_DRILLING && be.state != STATE_NO_POWER) {
            if (blockState.getValue(ExplorationDrillBlock.ACTIVE)) be.sync();
            return;
        }
        BlockPos hole = be.hole();
        if (SurveySite.moved(level, pos, hole, MOVE_TOLERANCE)) {
            be.finish(serverLevel, ExplorationDrillDiagnostic.MOVED);
            return;
        }
        // No block will be logged below the limit, so don't wait for a chunk or spend FE there.
        if (be.cursorY <= be.bottomLimit()) {
            be.finish(serverLevel, ExplorationDrillDiagnostic.DEPTH_LIMIT);
            return;
        }
        boolean missing = !FocusedSeismicScan.loaded(serverLevel, hole, be.surveyRear, be.cursorY);
        if (be.waitingForGround != missing) {
            be.waitingForGround = missing;
            be.sync();
        }
        if (missing) {
            be.impactTick = -1;
            return;
        }
        int cost = be.energyPerTick();
        if (!be.energy.hasEnergy(cost)) {
            be.impactTick = -1;
            if (be.state != STATE_NO_POWER) {
                be.state = STATE_NO_POWER;
                be.sync();
            }
            return;
        }
        if (be.state == STATE_NO_POWER) {
            be.state = STATE_DRILLING;
            be.sync();
        }
        be.energy.consume(cost);
        long tick = serverLevel.getGameTime();
        if (tick >= be.nextPulseTick) {
            be.nextPulseTick = tick + PrecisionSeismicStroke.PERIOD;
            be.impactTick = tick + PrecisionSeismicStroke.CONTACT;
            serverLevel.blockEvent(pos, blockState.getBlock(), WINDUP_EVENT, 0);
        }
        if (be.impactTick >= 0 && tick >= be.impactTick) {
            be.impactTick = -1;
            serverLevel.playSound(
                    null,
                    pos,
                    ModSounds.SEISMIC_STATION_THUMP.get(),
                    SoundSource.BLOCKS,
                    0.53F,
                    1.28F);
        }
        if (++be.progress < be.ticksPerBlock()) {
            be.setChanged();
            return;
        }
        be.progress = 0;
        var reading =
                FocusedSeismicScan.read(
                        serverLevel,
                        hole,
                        be.surveyRear,
                        be.cursorY,
                        CaveAnalyzer.installed(be.surveyAnalyzer));
        be.recordLayer(reading);
        be.lidar.layer(
                hole,
                be.surveyRear,
                be.cursorY,
                reading,
                be.surveyAnalyzer,
                serverLevel.getGameTime());
        be.cursorY--;
        be.setChanged();
    }

    private void recordLayer(FocusedSeismicScan.Reading reading) {
        cavityContacts += reading.cavities().size();
        for (var entry : reading.oreContacts().entrySet()) {
            int existing = -1;
            for (int i = bands.size() - 1; i >= 0; i--) {
                Band candidate = bands.get(i);
                if (candidate.ore().equals(entry.getKey()) && candidate.bottom() == cursorY + 1) {
                    existing = i;
                    break;
                }
            }
            if (existing >= 0) {
                Band previous = bands.get(existing);
                bands.set(
                        existing,
                        new Band(
                                previous.ore(),
                                previous.top(),
                                cursorY,
                                previous.contacts() + entry.getValue()));
            } else if (bands.size() < PrecisionSurveyReport.MAX_ECHOES) {
                bands.add(new Band(entry.getKey(), cursorY, cursorY, entry.getValue()));
            } else {
                truncated = true;
            }
        }
    }

    private void finish(ServerLevel serverLevel, ExplorationDrillDiagnostic reason) {
        waitingForGround = false;
        endReason = reason;
        progress = 0;
        int layers = Math.clamp(topY - cursorY, 0, 512);
        int bottom = layers == 0 ? hole().getY() : cursorY + 1;
        List<PrecisionSurveyReport.Echo> echoes = new ArrayList<>();
        for (Band band : bands) {
            echoes.add(
                    new PrecisionSurveyReport.Echo(
                            band.top(),
                            band.bottom(),
                            band.contacts(),
                            classify(serverLevel, band)));
        }
        lidar.finish(
                hole(),
                surveyRear,
                bottom,
                surveyScanner,
                surveyAnalyzer,
                serverLevel.getGameTime(),
                echoes);
        lastReport =
                new PrecisionSurveyReport(
                        hole(),
                        bottom,
                        layers,
                        surveyScanner,
                        surveyAnalyzer,
                        cavityContacts,
                        truncated,
                        false,
                        echoes);
        serverLevel.playSound(
                null,
                worldPosition,
                ModSounds.SEISMIC_STATION_FINISH.get(),
                SoundSource.BLOCKS,
                0.48F,
                1.25F);
        state = STATE_DONE;
        sync();
    }

    /**
     * Focused reflections are still an inference: retain uncertainty even at maximum scanner level.
     */
    private List<BoreholeLog.Analysis> classify(ServerLevel level, Band echo) {
        ResourceLocation dimension = level.dimension().location();
        NaturalGeology.Setting setting = NaturalGeology.Setting.forDimension(dimension.toString());
        double y = (echo.top() + echo.bottom()) * 0.5D;
        double[] truth =
                OreIdentification.expectedOre(
                        NaturalGeology.host(setting, y), RockPhysics.forOre(echo.ore()));
        var precision =
                OreIdentification.Precision.survey(
                        surveyScanner, 8.0D + Math.sqrt(echo.contacts()));
        var observation =
                OreIdentification.measure(
                        truth,
                        y,
                        true,
                        precision,
                        SeedHash.combine(
                                level.getSeed() ^ ANALYSIS_SALT, hole().asLong(), echo.top()));
        var result =
                OreIdentification.identify(
                        observation,
                        OreSignatureTable.forAnalysis(dimension),
                        height -> NaturalGeology.host(setting, height),
                        setting,
                        precision,
                        true);
        if (!ScannerUpgrade.namesOres(surveyScanner)) result = result.byCategory();
        return result.candidates().stream()
                .filter(c -> c.source() == OreIdentification.Source.ORE)
                .filter(c -> c.probability() >= 0.02D)
                .limit(PrecisionSurveyReport.MAX_CANDIDATES)
                .map(
                        c ->
                                new BoreholeLog.Analysis(
                                        c.oreId() == null ? "" : c.oreId(),
                                        c.category() == null ? -1 : c.category().ordinal(),
                                        (float) c.probability()))
                .toList();
    }

    private void sync() {
        setChanged();
        if (level instanceof ServerLevel serverLevel) {
            boolean active = state == STATE_DRILLING && !waitingForGround;
            BlockState current = getBlockState();
            if (current.hasProperty(ExplorationDrillBlock.ACTIVE)
                    && current.getValue(ExplorationDrillBlock.ACTIVE) != active) {
                serverLevel.setBlock(
                        worldPosition, current.setValue(ExplorationDrillBlock.ACTIVE, active), 3);
                syncPartAppearance();
            }
        }
    }

    private void syncPartAppearance() {
        if (!(level instanceof ServerLevel)
                || !getBlockState().getValue(ExplorationDrillBlock.BODY)) return;
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        var state = getBlockState();
        var rear = state.getValue(ExplorationDrillBlock.FACING);
        for (BlockPos pos : structure.positions(worldPosition, rear)) {
            if (pos.equals(worldPosition) || !level.hasChunkAt(pos)) continue;
            var part = level.getBlockState(pos);
            if (part.is(ModBlocks.EXPLORATION_DRILL_PART.get())
                    && structure.originFromPart(pos, part).equals(worldPosition)) {
                var wanted = ExplorationDrillPart.appearance(part, state);
                if (part != wanted)
                    level.setBlock(
                            pos, wanted, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean modern = tag.getInt("PrecisionSurveyFormat") == 1;
        state = tag.getInt("State");
        boolean discardedRun = !modern && (state == STATE_DRILLING || state == STATE_NO_POWER);
        if (discardedRun) state = STATE_IDLE;
        waitingForGround = false;
        nextPulseTick = 0;
        impactTick = -1;
        endReason =
                tag.contains("EndReason")
                        ? ExplorationDrillDiagnostic.byId(tag.getInt("EndReason"))
                        : ExplorationDrillDiagnostic.UNKNOWN_END;
        if (!endReason.finished()) endReason = ExplorationDrillDiagnostic.UNKNOWN_END;
        hole = tag.contains("Hole") && !discardedRun ? BlockPos.of(tag.getLong("Hole")) : null;
        topY = tag.getInt("Top");
        cursorY = tag.getInt("Cursor");
        progress = modern ? Math.clamp(tag.getInt("Progress"), 0, 200) : 0;
        surveyRear =
                modern
                        ? Direction.from2DDataValue(tag.getInt("SurveyRear"))
                        : getBlockState().getValue(ExplorationDrillBlock.FACING);
        surveyScanner = ScannerUpgrade.clamp(tag.getInt("SurveyScanner"));
        surveyAnalyzer = CaveAnalyzer.clamp(tag.getInt("SurveyAnalyzer"));
        cavityContacts = Math.clamp(tag.getInt("CavityContacts"), 0, 8192);
        truncated = tag.getBoolean("EchoTruncated");
        bands.clear();
        var savedBands = tag.getList("ReflectionBands", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(savedBands.size(), PrecisionSurveyReport.MAX_ECHOES); i++) {
            var row = savedBands.getCompound(i);
            ResourceLocation material = ResourceLocation.tryParse(row.getString("Ore"));
            int upper = row.getInt("Top"), lower = row.getInt("Bottom");
            int count = Math.clamp(row.getInt("Contacts"), 0, 8192);
            if (material != null && upper >= lower && count > 0)
                bands.add(new Band(material, upper, lower, count));
        }
        if (tag.contains("Energy")) energy.deserializeNBT(registries, tag.get("Energy"));
        if (discardedRun) lidar.start();
        else lidar.load(tag.getCompound("Lidar"));
        lastReport =
                tag.contains("FocusedReport")
                        ? PrecisionSurveyReport.CODEC
                                .parse(NbtOps.INSTANCE, tag.get("FocusedReport"))
                                .result()
                                .orElse(null)
                        : null;
        if (lastReport == null && tag.contains("LastReport")) {
            lastReport =
                    BoreholeLog.CODEC
                            .parse(NbtOps.INSTANCE, tag.get("LastReport"))
                            .result()
                            .map(PrecisionSurveyReport::fromLegacy)
                            .orElse(null);
        }
        if (lastReport == null && tag.contains("Output")) {
            var legacyOutput = new SimpleContainer(1);
            ContainerHelper.loadAllItems(
                    tag.getCompound("Output"), legacyOutput.getItems(), registries);
            var old = legacyOutput.getItem(0).get(ModDataComponents.BOREHOLE_LOG.get());
            if (old != null) lastReport = PrecisionSurveyReport.fromLegacy(old);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("PrecisionSurveyFormat", 1);
        tag.putInt("State", state);
        tag.putInt("EndReason", endReason.id());
        if (hole != null) tag.putLong("Hole", hole.asLong());
        tag.putInt("Top", topY);
        tag.putInt("Cursor", cursorY);
        tag.putInt("Progress", progress);
        tag.putInt("SurveyRear", surveyRear.get2DDataValue());
        tag.putInt("SurveyScanner", surveyScanner);
        tag.putInt("SurveyAnalyzer", surveyAnalyzer);
        tag.putInt("CavityContacts", cavityContacts);
        tag.putBoolean("EchoTruncated", truncated);
        ListTag encoded = new ListTag();
        for (var band : bands) {
            CompoundTag row = new CompoundTag();
            row.putString("Ore", band.ore().toString());
            row.putInt("Top", band.top());
            row.putInt("Bottom", band.bottom());
            row.putInt("Contacts", band.contacts());
            encoded.add(row);
        }
        tag.put("ReflectionBands", encoded);
        tag.put("Energy", energy.serializeNBT(registries));
        tag.put("Lidar", dev.world.geology.lidar.LidarMapStorage.save(lidar.map()));
        if (lastReport != null)
            PrecisionSurveyReport.CODEC
                    .encodeStart(NbtOps.INSTANCE, lastReport)
                    .result()
                    .ifPresent(value -> tag.put("FocusedReport", value));
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        int current = scannerLevel();
        if (current > 0) {
            components.set(ModDataComponents.SCANNER_LEVEL.get(), current);
        }
        int analyzer = analyzerLevel();
        if (analyzer > 0) {
            components.set(ModDataComponents.ANALYZER_LEVEL.get(), analyzer);
        }
    }
}
