package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.command.OreDepositLocateService;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LocateCellGameTests {
    /**
     * /locate walks cells around the player; a cell must yield its own candidates. Swapped anchor
     * axes once returned the cell mirrored across x = z, so far from that diagonal every
     * MEDIUM/LARGE search came up empty. Each candidate must also be validated the way worldgen
     * will place it.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void locateCandidatesBelongToTheirCell(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        int checked = 0;
        for (OreDepositTier tier :
                new OreDepositTier[] {OreDepositTier.MEDIUM, OreDepositTier.LARGE}) {
            var resolver = DepositResolvers.forTier(tier);
            int cellChunks = resolver.layout().cellSizeChunks();
            for (String material : new String[] {"quartz", "gold"}) {
                ResourceLocation requested =
                        DepositCandidateResolver.oreForTag(
                                        ResourceLocation.parse("c:ores/" + material))
                                .orElseThrow();
                var block = BuiltInRegistries.BLOCK.get(requested);
                ResourceLocation ore =
                        BuiltInRegistries.BLOCK.getKey(
                                OreUnifier.canonicalMaterialBlockFor(block).orElse(block));
                // Near the origin, and far from the diagonal where a mirrored cell is hundreds of
                // thousands of blocks away.
                for (int[] base :
                        new int[][] {
                            {-6, -6}, {300_000 / (cellChunks * 16), 100_000 / (cellChunks * 16)}
                        }) {
                    for (int cellX = base[0]; cellX < base[0] + 12; cellX++) {
                        for (int cellZ = base[1]; cellZ < base[1] + 12; cellZ++) {
                            for (DepositCandidate candidate :
                                    resolver.getCandidatesForCell(nether, cellX, cellZ, ore)) {
                                checked++;
                                helper.assertTrue(
                                        Math.floorDiv(candidate.sourceChunkX(), cellChunks) == cellX
                                                && Math.floorDiv(
                                                                candidate.sourceChunkZ(),
                                                                cellChunks)
                                                        == cellZ
                                                && DepositLayouts.chunkX(
                                                                resolver.sourceChunkKey(
                                                                        cellX, cellZ))
                                                        == candidate.sourceChunkX()
                                                && DepositLayouts.chunkZ(
                                                                resolver.sourceChunkKey(
                                                                        cellX, cellZ))
                                                        == candidate.sourceChunkZ(),
                                        tier
                                                + " "
                                                + material
                                                + " cell "
                                                + cellX
                                                + ","
                                                + cellZ
                                                + " returned source chunk "
                                                + candidate.sourceChunkX()
                                                + ","
                                                + candidate.sourceChunkZ());
                                // LARGE validation requires stone at the exact center, which must
                                // therefore be sampled.
                                helper.assertTrue(
                                        new TieredDepositSampler()
                                                        .createSamples(candidate, resolver.layout())
                                                        .stream()
                                                        .anyMatch(
                                                                sample ->
                                                                        sample.pos()
                                                                                .equals(
                                                                                        candidate
                                                                                                .center())),
                                        tier
                                                + " "
                                                + material
                                                + " validation does not sample the center "
                                                + candidate.center());
                                // Worldgen fits the lens height before planning; locate must
                                // already report that center.
                                var fitted =
                                        OreDepositFeature.fitCompactCandidate(
                                                nether, tier.index(), null, candidate);
                                helper.assertTrue(
                                        fitted != null
                                                && fitted.center().equals(candidate.center()),
                                        tier
                                                + " "
                                                + material
                                                + " candidate "
                                                + candidate.center()
                                                + " is not height-fitted like worldgen");
                            }
                        }
                    }
                }
            }
        }
        helper.assertTrue(checked > 0, "No MEDIUM/LARGE candidates to check");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 12000)
    public static void locatePrefetchReturnsValidatedUnloadedDeposit(GameTestHelper helper) {
        locateUnloadedDeposit(helper, OreDepositTier.LARGE);
    }

    @GameTest(template = "empty", timeoutTicks = 12000)
    public static void locatePrefetchReturnsValidatedUnloadedMediumDeposit(GameTestHelper helper) {
        locateUnloadedDeposit(helper, OreDepositTier.MEDIUM);
    }

    private static void locateUnloadedDeposit(GameTestHelper helper, OreDepositTier tier) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        var expected = new AtomicReference<DepositCandidate>();
        var found = new AtomicReference<LocatedDeposit>();
        var failure = new AtomicReference<String>();
        // Pick a real seed-dependent candidate independently of the incremental window. Do not
        // assume that a fixed ore/tier will be present near arbitrary coordinates for every seed.
        java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> referenceDeposit(nether, tier),
                        net.minecraft.Util.backgroundExecutor())
                .whenComplete(
                        (candidate, error) ->
                                nether.getServer()
                                        .execute(
                                                () -> {
                                                    if (error != null || candidate == null) {
                                                        failure.set(
                                                                error != null
                                                                        ? error.toString()
                                                                        : "No viable seed fixture");
                                                        return;
                                                    }
                                                    expected.set(candidate);
                                                    OreDepositLocateService.submit(
                                                            nether,
                                                            candidate.center(),
                                                            candidate.oreId(),
                                                            List.of(candidate.tier()),
                                                            12,
                                                            (result, locateError, metrics) -> {
                                                                OresAndDrillsMod.LOGGER.info(
                                                                        "Locate unloaded-world verification: {}",
                                                                        metrics);
                                                                if (locateError != null)
                                                                    failure.set(
                                                                            locateError.toString());
                                                                else if (result.isEmpty())
                                                                    failure.set(
                                                                            "Locate missed the reference deposit");
                                                                else found.set(result.get());
                                                            });
                                                }));
        helper.succeedWhen(
                () -> {
                    helper.assertTrue(failure.get() == null, String.valueOf(failure.get()));
                    LocatedDeposit result = found.get();
                    helper.assertTrue(result != null, "Waiting for asynchronous search");
                    DepositCandidate candidate = result.candidate();
                    helper.assertTrue(
                            result.status() == DepositLocateStatus.SEED_PREDICTED,
                            "Unexplored terrain is a forecast, not confirmed");
                    helper.assertTrue(
                            expected.get().equals(candidate), "Unexpected candidate near fixture");
                    helper.assertTrue(
                            nether.getChunkSource()
                                            .getChunkNow(
                                                    candidate.sourceChunkX(),
                                                    candidate.sourceChunkZ())
                                    == null,
                            "Locate loaded the source chunk");
                });
    }

    private static DepositCandidate referenceDeposit(ServerLevel nether, OreDepositTier tier) {
        var resolver = DepositResolvers.forTier(tier);
        int size = resolver.layout().cellSizeBlocks();
        int x = Math.floorDiv(300_000, size);
        int z = Math.floorDiv(100_000, size);
        for (int dx = 0; dx < 64; dx++) {
            for (int dz = 0; dz < 64; dz++) {
                long anchor = resolver.sourceChunkKey(x + dx, z + dz);
                var selected =
                        OreDepositFeature.predictedCompactMaterial(
                                nether,
                                DepositLayouts.chunkX(anchor),
                                DepositLayouts.chunkZ(anchor),
                                tier.index());
                if (selected.isEmpty()) continue;
                var block = BuiltInRegistries.BLOCK.get(selected.get().oreId());
                ResourceLocation ore =
                        BuiltInRegistries.BLOCK.getKey(
                                OreUnifier.canonicalMaterialBlockFor(block).orElse(block));
                for (DepositCandidate candidate :
                        resolver.getCandidatesForCell(nether, x + dx, z + dz, ore)) {
                    if (OreDepositFeature.compactCandidateGenerates(nether, candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }
}
