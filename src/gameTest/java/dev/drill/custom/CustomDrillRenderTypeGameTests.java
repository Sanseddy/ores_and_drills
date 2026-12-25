package dev.drill.custom;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.OresAndDrillsMod;
import dev.drill.custom.CustomDrillAppearance.RenderMode;
import dev.registry.ModBlocks;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillRenderTypeGameTests {
    private static final ResourceLocation PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_render_type_test");
    private static final ResourceLocation KINETIC_PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_kinetic_render_type_test");

    private CustomDrillRenderTypeGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void renderTypeOverridesFollowPriorityRemovalSyncAndNbt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, PROFILE);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Render type fixture drill missing");
        assertMode(helper, drill, RenderMode.CUTOUT_MIPPED, "base appearance");
        helper.assertTrue(
                "cutout_mipped".equals(syncedRenderType(level, drill)),
                "Base render_type was not exposed in ResolvedVisual");

        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                "Glass head component was rejected");
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.TRANSLUCENT, "head component");
        helper.assertTrue(
                drill.appearance().texture().getPath().endsWith("glass.png"),
                "Head component texture was not applied");
        helper.assertTrue(
                "translucent".equals(syncedRenderType(level, drill)),
                "Translucent override was not synchronized");

        helper.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false).isEmpty(),
                "Accent module was rejected");
        tick(level, pos, drill);
        assertMode(
                helper,
                drill,
                RenderMode.TRANSLUCENT,
                "higher-priority texture-only module must not clear lower render_type");
        helper.assertTrue(
                drill.appearance().texture().getPath().endsWith("gold_block.png"),
                "Higher-priority texture did not win");

        helper.assertTrue(
                drill.modules().insertItem(1, new ItemStack(Items.GOLD_INGOT), false).isEmpty(),
                "Solid module was rejected");
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.SOLID, "solid module priority");
        helper.assertTrue(
                drill.appearance().texture().getPath().endsWith("gold_block.png"),
                "Texture-only field priority was lost");
        helper.assertTrue(
                "solid".equals(syncedRenderType(level, drill)),
                "Solid override was not synchronized");

        helper.assertTrue(
                drill.modules().extractItem(1, 1, false).is(Items.GOLD_INGOT),
                "Could not remove solid module");
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.TRANSLUCENT, "removing higher render_type");
        drill.modules().extractItem(0, 1, false);
        tick(level, pos, drill);
        assertMode(
                helper,
                drill,
                RenderMode.TRANSLUCENT,
                "removing accent module must keep head render_type");
        helper.assertTrue(
                drill.appearance().texture().getPath().endsWith("glass.png"),
                "Head texture did not return after removing the higher-priority module");

        drill.heads().extractItem(0, 1, false);
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.CUTOUT_MIPPED, "removing head component");
        helper.assertTrue(
                drill.appearance().texture().getPath().endsWith("diamond_block.png"),
                "Base texture did not return after removing the head component");
        helper.assertTrue(
                "cutout_mipped".equals(syncedRenderType(level, drill)),
                "Base render_type was not restored in ResolvedVisual");

        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                "Head component could not be reinstalled");
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.TRANSLUCENT, "reinstalled head component");
        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(
                saved.getCompound("ProfileSections")
                        .getString("appearance")
                        .contains("render_type"),
                "Base render_type was not retained in saved profile appearance");
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        tick(level, pos, restored);
        assertMode(helper, restored, RenderMode.TRANSLUCENT, "restored component render_type");
        helper.assertTrue(
                restored.appearance().texture().getPath().endsWith("glass.png")
                        && "translucent".equals(syncedRenderType(level, restored)),
                "Component render_type or texture was lost across NBT load");

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void reloadUpdatesBaseAndComponentRenderTypes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceManager baseResources = level.getServer().getResourceManager();
        ResourceLocation fixture =
                ResourceLocation.fromNamespaceAndPath(
                        "ores_and_drills", "custom_drills/runtime_render_type_test.json");
        try {
            JsonObject changed =
                    JsonParser.parseString(readResource(baseResources, fixture)).getAsJsonObject();
            changed.getAsJsonObject("appearance").addProperty("render_type", "cutout");
            changed.getAsJsonObject("components")
                    .getAsJsonObject("glass_tip")
                    .getAsJsonObject("visual")
                    .addProperty("render_type", "solid");
            ResourceManager overlay =
                    new OverlayResourceManager(baseResources, Map.of(fixture, changed.toString()));

            BlockPos pos = placeDrill(helper, PROFILE);
            CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
            helper.assertTrue(drill != null, "Render type fixture drill missing");
            helper.assertTrue(
                    drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                    "Glass head component was rejected");
            tick(level, pos, drill);
            assertMode(helper, drill, RenderMode.TRANSLUCENT, "pre-reload component render_type");

            CustomDrillProfiles.Profile before = CustomDrillProfiles.get(PROFILE);
            CustomDrillProfiles.reload(overlay);
            CustomDrillProfiles.Profile after = CustomDrillProfiles.get(PROFILE);
            helper.assertTrue(
                    before != null && after != null && before != after,
                    "Render type fixture profile was not replaced by reload");
            helper.assertTrue(
                    after != null && after.appearance().renderMode() == RenderMode.CUTOUT,
                    "Reloaded base render_type was not parsed");
            tick(level, pos, drill);
            assertMode(helper, drill, RenderMode.SOLID, "reloaded component render_type");
            helper.assertTrue(
                    drill.baseAppearance().renderMode() == RenderMode.CUTOUT
                            && "solid".equals(syncedRenderType(level, drill)),
                    "Reload did not refresh base and component render_type");
            CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(
                    saved.getCompound("ProfileSections")
                            .getString("appearance")
                            .contains("\"render_type\":\"cutout\""),
                    "Reloaded profile appearance did not keep updated render_type");
            drill.heads().extractItem(0, 1, false);
            tick(level, pos, drill);
            assertMode(helper, drill, RenderMode.CUTOUT, "reloaded base after component removal");
            helper.assertTrue(
                    "cutout".equals(syncedRenderType(level, drill)),
                    "Reloaded base render_type was not synchronized");
        } finally {
            CustomDrillProfiles.reload(baseResources);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void neighborFacesStayVisibleAroundModeledCoreAndParts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, PROFILE);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Render type fixture drill missing");
        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                "Glass head component was rejected");
        tick(level, pos, drill);
        assertMode(helper, drill, RenderMode.TRANSLUCENT, "translucent occlusion fixture");

        Direction front = level.getBlockState(pos).getValue(CustomDrillBlocks.FACING);
        Set<BlockPos> body = bodyCells(pos, front, 2, 2, 2);
        surroundBody(level, pos, body);
        assertNeighborFacesVisible(helper, level, body, "core/part translucent body");
        helper.assertTrue(
                level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)
                        && Block.shouldRenderFace(
                                Blocks.GRASS_BLOCK.defaultBlockState(),
                                level,
                                pos.below(),
                                Direction.UP,
                                pos),
                "Floor face below the modeled controller was culled");

        for (Block block :
                List.of(ModBlocks.CUSTOM_DRILL.get(), ModBlocks.CUSTOM_DRILL_PART.get())) {
            BlockState fallback = block.defaultBlockState();
            helper.assertTrue(
                    fallback.getRenderShape() == RenderShape.MODEL
                            && !fallback.canOcclude()
                            && fallback.getOcclusionShape(level, pos).isEmpty(),
                    "Unmodeled fallback lost render shape or started occluding neighbors: "
                            + fallback);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void kineticPortNeighborFacesStayVisibleAndHitboxIsUnchanged(
            GameTestHelper helper) {
        if (!CustomDrillKinetics.available()) {
            OresAndDrillsMod.LOGGER.info(
                    "Kinetic render type occlusion test skipped: Create is not installed");
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper, KINETIC_PROFILE);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        helper.assertTrue(drill != null, "Kinetic render type fixture drill missing");
        assertMode(helper, drill, RenderMode.TRANSLUCENT, "kinetic base appearance");

        Direction front = level.getBlockState(pos).getValue(CustomDrillBlocks.FACING);
        Set<BlockPos> body = bodyCells(pos, front, 2, 2, 2);
        BlockPos portPos = CustomDrillBlocks.cell(pos, front, 0, 1, 0);
        BlockState port = level.getBlockState(portPos);
        helper.assertTrue(CustomDrillKinetics.isPort(port), "Kinetic port cell was not installed");
        helper.assertTrue(
                port.getRenderShape() == RenderShape.INVISIBLE,
                "Modeled kinetic port should hide only its baked cube");
        helper.assertTrue(
                !port.canOcclude() && port.getOcclusionShape(level, portPos).isEmpty(),
                "Modeled kinetic port still occludes neighbor faces");
        BlockState fallbackPort =
                CustomDrillKinetics.portState(front, 0, 1, 0, Direction.UP, false);
        helper.assertTrue(
                fallbackPort != null
                        && fallbackPort.getRenderShape() == RenderShape.MODEL
                        && !fallbackPort.canOcclude()
                        && fallbackPort.getOcclusionShape(level, portPos).isEmpty(),
                "Unmodeled kinetic port render shape or occlusion is wrong");

        surroundBody(level, pos, body);
        assertNeighborFacesVisible(helper, level, body, "kinetic port body");
        helper.assertTrue(
                Block.shouldRenderFace(
                        Blocks.GRASS_BLOCK.defaultBlockState(),
                        level,
                        portPos.below(),
                        Direction.UP,
                        portPos),
                "Floor face below the kinetic port was culled");
        helper.succeed();
    }

    private static BlockPos placeDrill(GameTestHelper helper, ResourceLocation id) {
        ServerLevel level = helper.getLevel();
        CustomDrillProfiles.Profile profile = CustomDrillProfiles.get(id);
        if (profile == null) throw new IllegalStateException("Missing fixture " + id);
        BlockPos base = helper.absolutePos(new BlockPos(4, 4, 4));
        BlockPos pos = base.offset(footprintNudge(base.getX()), 0, footprintNudge(base.getZ()));
        for (int x = -1; x <= 2; x++)
            for (int z = -1; z <= 2; z++) {
                level.setBlock(
                        pos.offset(x, -1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                for (int y = 0; y <= 3; y++)
                    if (x != 0 || z != 0 || y > 0)
                        level.setBlock(
                                pos.offset(x, y, z),
                                Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_ALL);
            }
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        ModBlocks.CUSTOM_DRILL
                .get()
                .setPlacedBy(
                        level,
                        pos,
                        level.getBlockState(pos),
                        null,
                        CustomDrillBlocks.kit(id, profile.name()));
        return pos;
    }

    private static int footprintNudge(int coordinate) {
        return Math.floorMod(coordinate, 16) == 15 ? -2 : 0;
    }

    private static Set<BlockPos> bodyCells(
            BlockPos pos, Direction front, int width, int depth, int height) {
        Set<BlockPos> cells = new HashSet<>();
        for (int x = 0; x < width; x++)
            for (int y = 0; y < height; y++)
                for (int z = 0; z < depth; z++)
                    cells.add(CustomDrillBlocks.cell(pos, front, x, y, z));
        return cells;
    }

    private static void surroundBody(ServerLevel level, BlockPos pos, Set<BlockPos> body) {
        for (int x = -1; x <= 2; x++)
            for (int z = -1; z <= 2; z++) {
                BlockPos floor = pos.offset(x, -1, z);
                if (!body.contains(floor))
                    level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                BlockPos ceiling = pos.offset(x, 2, z);
                if (!body.contains(ceiling))
                    level.setBlock(
                            ceiling, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
                for (int y = 0; y <= 1; y++) {
                    BlockPos wall = pos.offset(x, y, z);
                    if (!body.contains(wall))
                        level.setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
    }

    private static void assertNeighborFacesVisible(
            GameTestHelper helper, ServerLevel level, Set<BlockPos> body, String label) {
        for (BlockPos cell : body) {
            BlockState state = level.getBlockState(cell);
            helper.assertTrue(
                    state.getRenderShape() == RenderShape.INVISIBLE,
                    label + " body must hide its baked cube at " + cell);
            helper.assertTrue(
                    !state.canOcclude() && state.getOcclusionShape(level, cell).isEmpty(),
                    label + " body must not occlude neighbors at " + cell + ": " + state);
            var expectedShape = CustomDrillBlocks.shapeForPart(state, level, cell);
            helper.assertTrue(
                    !expectedShape.isEmpty()
                            && state.getCollisionShape(level, cell).equals(expectedShape)
                            && state.getShape(level, cell).equals(expectedShape),
                    label + " changed collision or selection shape at " + cell);
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = cell.relative(direction);
                if (body.contains(neighbor)) continue;
                BlockState shell = level.getBlockState(neighbor);
                boolean visible =
                        Block.shouldRenderFace(
                                shell, level, neighbor, direction.getOpposite(), cell);
                helper.assertTrue(
                        visible,
                        label
                                + " culled neighbor face at "
                                + neighbor
                                + " toward "
                                + cell
                                + " shell="
                                + shell
                                + " body="
                                + state);
            }
        }
    }

    private static void tick(ServerLevel level, BlockPos pos, CustomDrillEntity drill) {
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
    }

    private static void assertMode(
            GameTestHelper helper, CustomDrillEntity drill, RenderMode expected, String label) {
        helper.assertTrue(
                drill.appearance().renderMode() == expected,
                label
                        + ": expected "
                        + expected.id()
                        + " but got "
                        + drill.appearance().renderMode().id());
    }

    private static String syncedRenderType(ServerLevel level, CustomDrillEntity drill) {
        CompoundTag tag = drill.getUpdateTag(level.registryAccess());
        return tag.getCompound("ResolvedVisual").getString("RenderType");
    }

    private static String readResource(ResourceManager resources, ResourceLocation id) {
        try (var reader = resources.getResourceOrThrow(id).openAsReader()) {
            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[2048];
            int count;
            while ((count = reader.read(buffer)) > 0) builder.append(buffer, 0, count);
            return builder.toString();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read " + id, exception);
        }
    }

    private static final class OverlayResourceManager implements ResourceManager {
        private final ResourceManager delegate;
        private final Map<ResourceLocation, String> overrides;

        OverlayResourceManager(ResourceManager delegate, Map<ResourceLocation, String> overrides) {
            this.delegate = delegate;
            this.overrides = Map.copyOf(overrides);
        }

        @Override
        public Set<String> getNamespaces() {
            return delegate.getNamespaces();
        }

        @Override
        public List<Resource> getResourceStack(ResourceLocation id) {
            if (overrides.containsKey(id)) return List.of(resource(id));
            return delegate.getResourceStack(id);
        }

        @Override
        public Map<ResourceLocation, Resource> listResources(
                String path, Predicate<ResourceLocation> filter) {
            Map<ResourceLocation, Resource> result =
                    new LinkedHashMap<>(delegate.listResources(path, filter));
            for (ResourceLocation id : overrides.keySet()) {
                if (matches(path, filter, id)) result.put(id, resource(id));
            }
            return result;
        }

        @Override
        public Map<ResourceLocation, List<Resource>> listResourceStacks(
                String path, Predicate<ResourceLocation> filter) {
            Map<ResourceLocation, List<Resource>> result =
                    new LinkedHashMap<>(delegate.listResourceStacks(path, filter));
            for (ResourceLocation id : overrides.keySet()) {
                if (matches(path, filter, id)) result.put(id, List.of(resource(id)));
            }
            return result;
        }

        @Override
        public Optional<Resource> getResource(ResourceLocation id) {
            if (overrides.containsKey(id)) return Optional.of(resource(id));
            return delegate.getResource(id);
        }

        @Override
        public Stream<PackResources> listPacks() {
            return delegate.listPacks();
        }

        private boolean matches(
                String path, Predicate<ResourceLocation> filter, ResourceLocation id) {
            return filter.test(id)
                    && (id.getPath().startsWith(path + "/") || id.getPath().equals(path));
        }

        private Resource resource(ResourceLocation id) {
            Resource original = delegate.getResource(id).orElse(null);
            if (original == null) {
                throw new IllegalStateException(
                        "Override target missing from base resources: " + id);
            }
            byte[] bytes = overrides.get(id).getBytes(StandardCharsets.UTF_8);
            return new Resource(original.source(), () -> new ByteArrayInputStream(bytes));
        }
    }
}
