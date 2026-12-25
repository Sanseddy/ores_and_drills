package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.world.level.levelgen.OreDepositData;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Thaumaturge placement-order assertions, loaded only when the mod is installed. */
public final class ThaumaturgeConduitPlacementTestSupport {
    private static final ResourceLocation PROFILE =
            ResourceLocation.parse(CustomDrillEssentiaPlacementGameTests.PLACEMENT_PROFILE);
    private static final String TUBE_ID = "thaumaturge:tube";
    private static final String JAR_ID = "thaumaturge:jar_normal";
    private static final int SEED_ESSENTIA = 40;
    private static final int ORE_AMOUNT = 50;

    private ThaumaturgeConduitPlacementTestSupport() {}

    private static Block block(String id) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        if (block == Blocks.AIR) throw new AssertionError("Missing block " + id);
        return block;
    }

    private static Holder<IAspect> aspect(ServerLevel level, String id) {
        return level.registryAccess()
                .registryOrThrow(IAspect.REGISTRY_KEY)
                .getHolderOrThrow(
                        ResourceKey.create(IAspect.REGISTRY_KEY, ResourceLocation.parse(id)));
    }

    private static NamedPort requiredPort(CustomDrillProfiles.Profile profile, PortType type) {
        Optional<NamedPort> port =
                profile.layout().ports().stream().filter(p -> p.type() == type).findFirst();
        if (port.isEmpty()) {
            throw new AssertionError("Profile " + profile.id() + " has no " + type + " port");
        }
        return port.get();
    }

    private static void placeJarAndTube(
            GameTestHelper helper,
            ServerLevel level,
            Player player,
            BlockPos jarPosition,
            BlockPos tubePosition) {
        Block jarBlock = block(JAR_ID);
        Block tubeBlock = block(TUBE_ID);
        helper.assertTrue(
                level.setBlock(jarPosition, jarBlock.defaultBlockState(), Block.UPDATE_ALL),
                "Could not place jar at " + jarPosition);
        ItemStack tubeStack = new ItemStack(tubeBlock.asItem());
        BlockHitResult hit =
                new BlockHitResult(
                        Vec3.atCenterOf(jarPosition).add(0.0D, 0.5D, 0.0D),
                        Direction.UP,
                        jarPosition,
                        false);
        InteractionResult result =
                ((BlockItem) tubeStack.getItem())
                        .place(
                                new BlockPlaceContext(
                                        player, InteractionHand.MAIN_HAND, tubeStack, hit));
        helper.assertTrue(
                result.consumesAction() && level.getBlockState(tubePosition).is(tubeBlock),
                "Normal tube placement failed: result="
                        + result
                        + " expected="
                        + tubePosition
                        + " state="
                        + level.getBlockState(tubePosition));
    }

    private static boolean connected(BlockState state, Direction direction) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof BooleanProperty booleanProperty
                    && booleanProperty.getName().equals(direction.getName())) {
                return state.getValue(booleanProperty);
            }
        }
        throw new AssertionError("No connection property " + direction + " in " + state);
    }

    private static void assertTubeConnections(
            GameTestHelper helper,
            BlockState state,
            Block tubeBlock,
            Direction towardDrill,
            String label) {
        helper.assertTrue(state.is(tubeBlock), label + " is not a Thaumaturge tube: " + state);
        for (Direction direction : Direction.values()) {
            boolean expected = direction == towardDrill || direction == Direction.DOWN;
            boolean actual = connected(state, direction);
            helper.assertTrue(
                    actual == expected,
                    label
                            + " connection "
                            + direction.getName()
                            + " expected="
                            + expected
                            + " actual="
                            + actual
                            + " state="
                            + state);
        }
    }

    public static void normalPlacement(GameTestHelper helper, Direction front, boolean tubesFirst) {
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(new BlockPos(4, 4, 4));
        CustomDrillEssentiaPlacementGameTests.preparePad(level, core);
        CustomDrillProfiles.Profile profile = CustomDrillProfiles.get(PROFILE);
        helper.assertTrue(profile != null, "Missing placement test profile " + PROFILE);
        NamedPort inputPort = requiredPort(profile, PortType.ESSENTIA_IN);
        NamedPort outputPort = requiredPort(profile, PortType.ESSENTIA_OUT);

        BlockPos inputPortPos = CustomDrillBlocks.portCell(core, front, inputPort.connector());
        Direction inputFace = inputPort.connector().side().worldSide(front);
        BlockPos inputTubePos = inputPortPos.relative(inputFace);
        BlockPos sourceJarPos = inputTubePos.below();
        BlockPos outputPortPos = CustomDrillBlocks.portCell(core, front, outputPort.connector());
        Direction outputFace = outputPort.connector().side().worldSide(front);
        BlockPos outputTubePos = outputPortPos.relative(outputFace);
        BlockPos sinkJarPos = outputTubePos.below();

        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        String label = "order=" + (tubesFirst ? "tubes-first" : "drill-first") + " facing=" + front;
        if (tubesFirst) {
            placeJarAndTube(helper, level, player, sourceJarPos, inputTubePos);
            placeJarAndTube(helper, level, player, sinkJarPos, outputTubePos);
            CustomDrillEssentiaPlacementGameTests.placeDrillNormally(
                    helper, level, player, core, front, profile);
        } else {
            CustomDrillEssentiaPlacementGameTests.placeDrillNormally(
                    helper, level, player, core, front, profile);
            placeJarAndTube(helper, level, player, sourceJarPos, inputTubePos);
            placeJarAndTube(helper, level, player, sinkJarPos, outputTubePos);
        }

        Block tubeBlock = block(TUBE_ID);
        assertTubeConnections(
                helper,
                level.getBlockState(inputTubePos),
                tubeBlock,
                inputFace.getOpposite(),
                label + " input tube");
        assertTubeConnections(
                helper,
                level.getBlockState(outputTubePos),
                tubeBlock,
                outputFace.getOpposite(),
                label + " output tube");
        IEssentiaConduit inputConduit =
                level.getCapability(EssentiaCapabilities.CONDUIT, inputPortPos, inputFace);
        IEssentiaConduit outputConduit =
                level.getCapability(EssentiaCapabilities.CONDUIT, outputPortPos, outputFace);
        helper.assertTrue(
                inputConduit != null
                        && outputConduit != null
                        && inputConduit.connectsOn(inputFace)
                        && inputConduit.receivesOn(inputFace)
                        && outputConduit.connectsOn(outputFace)
                        && outputConduit.releasesOn(outputFace),
                label + " conduit capabilities missing or wrong on configured port faces");

        Holder<IAspect> ignis = aspect(level, "thaumaturge:ignis");
        IEssentiaStorage source =
                level.getCapability(EssentiaCapabilities.STORAGE, sourceJarPos, Direction.UP);
        IEssentiaStorage sink =
                level.getCapability(EssentiaCapabilities.STORAGE, sinkJarPos, Direction.UP);
        helper.assertTrue(source != null && sink != null, label + " jar capabilities missing");
        helper.assertTrue(
                source.insert(ignis, SEED_ESSENTIA, false) == SEED_ESSENTIA
                        && source.amount(ignis) == SEED_ESSENTIA
                        && sink.amount(ignis) == 0,
                label + " source jar could not be seeded");
        BlockPos orePos = core.below(2);
        CustomDrillPowerGameTests.deposit(level, orePos, ORE_AMOUNT);

        CustomDrillEntity placedDrill = (CustomDrillEntity) level.getBlockEntity(core);
        helper.assertTrue(placedDrill != null, label + " placed drill entity missing");
        System.out.println(
                "CONDUIT_PLACEMENT setup "
                        + label
                        + " inputTube="
                        + level.getBlockState(inputTubePos)
                        + " outputTube="
                        + level.getBlockState(outputTubePos)
                        + " conduit=true");

        helper.runAfterDelay(
                150,
                () -> {
                    int mined = ORE_AMOUNT - OreDepositData.remainingOreAt(level, orePos);
                    IEssentiaStorage liveSource =
                            level.getCapability(
                                    EssentiaCapabilities.STORAGE, sourceJarPos, Direction.UP);
                    IEssentiaStorage liveSink =
                            level.getCapability(
                                    EssentiaCapabilities.STORAGE, sinkJarPos, Direction.UP);
                    IEssentiaStorage inputStorage =
                            level.getCapability(
                                    EssentiaCapabilities.STORAGE, inputPortPos, inputFace);
                    IEssentiaStorage outputStorage =
                            level.getCapability(
                                    EssentiaCapabilities.STORAGE, outputPortPos, outputFace);
                    IEssentiaConduit inputTube =
                            level.getCapability(
                                    EssentiaCapabilities.CONDUIT,
                                    inputTubePos,
                                    inputFace.getOpposite());
                    IEssentiaConduit outputTube =
                            level.getCapability(
                                    EssentiaCapabilities.CONDUIT,
                                    outputTubePos,
                                    outputFace.getOpposite());
                    boolean readable =
                            liveSource != null
                                    && liveSink != null
                                    && inputStorage != null
                                    && outputStorage != null
                                    && inputTube != null
                                    && outputTube != null;
                    helper.assertTrue(readable, label + " essentia containers unreadable");
                    int sourceAmount = liveSource.amount(ignis);
                    int sinkAmount = liveSink.amount(ignis);
                    int inputAmount = inputStorage.amount(ignis);
                    int outputAmount = outputStorage.amount(ignis);
                    int inputTubeAmount = inputTube.heldAmount(inputFace.getOpposite());
                    int outputTubeAmount = outputTube.heldAmount(outputFace.getOpposite());
                    int total =
                            sourceAmount
                                    + sinkAmount
                                    + inputAmount
                                    + outputAmount
                                    + inputTubeAmount
                                    + outputTubeAmount;
                    helper.assertTrue(
                            mined > 0 && ORE_AMOUNT - mined > 0,
                            label + " did not mine ore: mined=" + mined);
                    helper.assertTrue(
                            sourceAmount < SEED_ESSENTIA && sinkAmount > 0,
                            label
                                    + " physical input/output transfer failed: source="
                                    + sourceAmount
                                    + " sink="
                                    + sinkAmount);
                    helper.assertTrue(
                            total == SEED_ESSENTIA - mined,
                            label
                                    + " essentia balance mismatch: expected="
                                    + (SEED_ESSENTIA - mined)
                                    + " stored="
                                    + total
                                    + " source="
                                    + sourceAmount
                                    + " input="
                                    + inputAmount
                                    + " tubeIn="
                                    + inputTubeAmount
                                    + " output="
                                    + outputAmount
                                    + " tubeOut="
                                    + outputTubeAmount
                                    + " sink="
                                    + sinkAmount);
                    assertTubeConnections(
                            helper,
                            level.getBlockState(inputTubePos),
                            tubeBlock,
                            inputFace.getOpposite(),
                            label + " input tube after transfer");
                    assertTubeConnections(
                            helper,
                            level.getBlockState(outputTubePos),
                            tubeBlock,
                            outputFace.getOpposite(),
                            label + " output tube after transfer");

                    CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(core);
                    helper.assertTrue(drill != null, label + " drill disappeared");
                    BlockState coreState = drill.getBlockState();
                    CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
                    CustomDrillEntity restored = new CustomDrillEntity(core, coreState);
                    restored.loadWithComponents(saved, level.registryAccess());
                    restored.setLevel(level);
                    IEssentiaStorage restoredInput =
                            restored.externalCapabilityAt(
                                                    coreState,
                                                    inputFace,
                                                    CustomDrillExternal.Kind.ESSENTIA)
                                            instanceof IEssentiaStorage storage
                                    ? storage
                                    : null;
                    IEssentiaStorage restoredOutput =
                            restored.externalCapabilityAt(
                                                    coreState,
                                                    outputFace,
                                                    CustomDrillExternal.Kind.ESSENTIA)
                                            instanceof IEssentiaStorage storage
                                    ? storage
                                    : null;
                    helper.assertTrue(
                            restored.layout() != null
                                    && restoredInput != null
                                    && restoredOutput != null
                                    && restoredInput.amount(ignis) == inputAmount
                                    && restoredOutput.amount(ignis) == outputAmount,
                            label + " NBT round trip lost essentia tank balance");
                    System.out.println(
                            "CONDUIT_PLACEMENT verify "
                                    + label
                                    + " inputTube="
                                    + level.getBlockState(inputTubePos)
                                    + " outputTube="
                                    + level.getBlockState(outputTubePos)
                                    + " mined="
                                    + mined
                                    + " source="
                                    + sourceAmount
                                    + " input="
                                    + inputAmount
                                    + " tubeIn="
                                    + inputTubeAmount
                                    + " output="
                                    + outputAmount
                                    + " tubeOut="
                                    + outputTubeAmount
                                    + " sink="
                                    + sinkAmount
                                    + " total="
                                    + total
                                    + " expected="
                                    + (SEED_ESSENTIA - mined)
                                    + " nbtInput="
                                    + restoredInput.amount(ignis)
                                    + " nbtOutput="
                                    + restoredOutput.amount(ignis));
                    helper.succeed();
                });
    }
}
