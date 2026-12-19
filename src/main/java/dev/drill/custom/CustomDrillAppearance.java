package dev.drill.custom;

import com.google.gson.JsonObject;
import dev.world.block.DrillHitboxModel;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/** Shared immutable display and static collision contract, compiled from server-owned data. */
public final class CustomDrillAppearance {
    private static final int MAX_GEOMETRY_CHARS = 32_768;
    private static final Set<String> APPEARANCE_FIELDS = Set.of(
            "model", "texture", "animations", "work_animation", "idle_animation",
            "collision", "collision_geometry", "collision_model", "effects");
    private static final Set<String> EFFECT_FIELDS = Set.of(
            "start_sound", "work_sound", "stop_sound", "break_sound",
            "work_particle", "start_particle", "stop_particle", "break_particle", "interval");
    private static final CustomDrillAppearance EMPTY =
            new CustomDrillAppearance(null, null, null, null, null, null, Effects.EMPTY);

    private final ResourceLocation model;
    private final ResourceLocation texture;
    private final ResourceLocation animations;
    private final RawAnimation workingAnimation;
    private final RawAnimation idleAnimation;
    private final VoxelShape[][][][] shapes;
    private final Effects effects;

    private CustomDrillAppearance(ResourceLocation model, ResourceLocation texture,
            ResourceLocation animations, RawAnimation workingAnimation, RawAnimation idleAnimation,
            VoxelShape[][][][] shapes, Effects effects) {
        this.model = model;
        this.texture = texture;
        this.animations = animations;
        this.workingAnimation = workingAnimation;
        this.idleAnimation = idleAnimation;
        this.shapes = shapes;
        this.effects = effects;
    }

    public static CustomDrillAppearance empty() { return EMPTY; }
    public ResourceLocation model() { return model; }
    public ResourceLocation texture() { return texture; }
    public ResourceLocation animations() { return animations; }
    public boolean modeled() { return model != null; }

    /**
     * Resolve an optional full geometry file from data/, not assets/. Transmit the actual geometry
     * used for collision with the definition so the local copy cannot diverge from the server.
     */
    public static void resolveGeometry(ResourceManager resources, JsonObject appearance)
            throws IOException {
        if (!appearance.has("collision_model") || appearance.has("collision_geometry")) return;
        var id = resource(appearance, "collision_model");
        try (Reader reader = resources.getResourceOrThrow(id).openAsReader()) {
            char[] chars = new char[MAX_GEOMETRY_CHARS + 1];
            int count = 0;
            while (count < chars.length) {
                int n = reader.read(chars, count, chars.length - count);
                if (n <= 0) break;
                count += n;
            }
            if (count > MAX_GEOMETRY_CHARS)
                throw new IOException("Collision model " + id + " exceeds 32768 characters");
            appearance.add("collision_geometry", GsonHelper.parse(new String(chars, 0, count)));
        }
    }

    public static CustomDrillAppearance parse(ResourceLocation id, int width, int depth,
            int height, JsonObject o) {
        if (o.isEmpty()) return EMPTY;
        checkFields(o, APPEARANCE_FIELDS, "appearance");
        ResourceLocation model = resource(o, "model");
        ResourceLocation texture = resource(o, "texture");
        ResourceLocation animations = resource(o, "animations");
        if ((model == null) != (texture == null))
            throw new IllegalArgumentException("appearance.model and texture must be set together");
        String work = string(o, "work_animation", "");
        String idle = string(o, "idle_animation", "");
        if ((!work.isEmpty() || !idle.isEmpty()) && (model == null || animations == null))
            throw new IllegalArgumentException("Animation names require an animation file and model");
        String collision = string(o, "collision", "solid");
        VoxelShape[][][][] shapes = null;
        switch (collision) {
            case "solid" -> {}
            case "model" -> {
                if (model == null || !o.has("collision_geometry"))
                    throw new IllegalArgumentException(
                            "Model collision requires appearance.model and server collision_geometry or collision_model");
                JsonObject geometry = GsonHelper.getAsJsonObject(o, "collision_geometry");
                if (geometry.toString().getBytes(StandardCharsets.UTF_8).length > MAX_GEOMETRY_CHARS)
                    throw new IllegalArgumentException("Collision geometry exceeds 32768 UTF-8 bytes");
                try {
                    shapes = compileShapes(geometry, width, depth, height);
                } catch (RuntimeException | IOException ex) {
                    throw new IllegalArgumentException("Invalid collision geometry for " + id + ": "
                            + ex.getMessage(), ex);
                }
            }
            default -> throw new IllegalArgumentException("appearance.collision must be solid or model");
        }
        JsonObject effects = o.has("effects") ? GsonHelper.getAsJsonObject(o, "effects") : new JsonObject();
        return new CustomDrillAppearance(model, texture, animations, loop(work), loop(idle),
                shapes, parseEffects(effects));
    }

    private static VoxelShape[][][][] compileShapes(JsonObject geometry, int w, int d, int h)
            throws IOException {
        var north = DrillHitboxModel.compileCustom(geometry, w, d, h);
        VoxelShape[][][][] oriented = new VoxelShape[4][w][h][d];
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int index = side.get2DDataValue();
            for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) for (int z = 0; z < d; z++)
                oriented[index][x][y][z] = DrillHitboxModel.rotateY(north[x][y][z], side);
        }
        return oriented;
    }

    public VoxelShape shape(Direction front, int x, int y, int z) {
        if (shapes == null || front.getAxis().isVertical()) return Shapes.block();
        var body = shapes[front.get2DDataValue()];
        if (x < 0 || x >= body.length || y < 0 || y >= body[x].length
                || z < 0 || z >= body[x][y].length) return Shapes.block();
        return body[x][y][z];
    }

    private static RawAnimation loop(String name) {
        return name.isEmpty() ? null : RawAnimation.begin().thenLoop(name);
    }

    public static void registerAnimations(CustomDrillEntity drill,
            AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(drill, "custom_drill", 0, state -> {
            CustomDrillAppearance appearance = drill.appearance();
            RawAnimation animation = drill.working() ? appearance.workingAnimation
                    : appearance.idleAnimation;
            return animation == null ? PlayState.STOP : state.setAndContinue(animation);
        }));
    }

    public static void playWorkEffects(ServerLevel level, BlockPos pos,
            CustomDrillAppearance appearance, boolean previouslyWorking, boolean working) {
        var effect = appearance.effects;
        if (effect == Effects.EMPTY) return;
        if (working != previouslyWorking) {
            sound(level, pos, working ? effect.startSound() : effect.stopSound());
            particle(level, pos, working ? effect.startParticle() : effect.stopParticle());
        }
        if (working && Math.floorMod(level.getGameTime() + pos.asLong(), effect.interval()) == 0) {
            sound(level, pos, effect.workSound());
            particle(level, pos, effect.workParticle());
        }
    }

    static void playBreakEffects(ServerLevel level, BlockPos pos, CustomDrillAppearance appearance) {
        sound(level, pos, appearance.effects.breakSound());
        particle(level, pos, appearance.effects.breakParticle());
    }

    private static void sound(ServerLevel level, BlockPos pos, ResourceLocation id) {
        if (id == null) return;
        var sound = BuiltInRegistries.SOUND_EVENT.getOptional(id)
                .orElseGet(() -> SoundEvent.createVariableRangeEvent(id));
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private static void particle(ServerLevel level, BlockPos pos, ResourceLocation id) {
        if (id == null) return;
        if (BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null) instanceof SimpleParticleType p)
            level.sendParticles(p, pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D,
                    3, 0.22, 0.14, 0.22, 0.02);
    }

    private static Effects parseEffects(JsonObject o) {
        if (o.isEmpty()) return Effects.EMPTY;
        checkFields(o, EFFECT_FIELDS, "appearance.effects");
        int interval = o.has("interval") ? o.getAsJsonPrimitive("interval").getAsBigDecimal().intValueExact() : 20;
        if (interval < 4 || interval > 1200)
            throw new IllegalArgumentException("appearance.effects.interval must be in [4, 1200]");
        return new Effects(resource(o, "start_sound"), resource(o, "work_sound"),
                resource(o, "stop_sound"), resource(o, "break_sound"),
                resource(o, "start_particle"), resource(o, "work_particle"),
                resource(o, "stop_particle"), resource(o, "break_particle"), interval);
    }

    private static ResourceLocation resource(JsonObject o, String name) {
        if (!o.has(name)) return null;
        String raw = string(o, name, "");
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null || raw.isEmpty() || id.getPath().length() > 160 || id.getPath().contains(".."))
            throw new IllegalArgumentException("Invalid resource ID for " + name);
        return id;
    }

    private static String string(JsonObject o, String name, String fallback) {
        if (!o.has(name)) return fallback;
        var value = o.get(name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException(name + " must be a string");
        String s = value.getAsString();
        if (s.length() > 192 || s.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid appearance setting " + name);
        return s;
    }

    private static void checkFields(JsonObject o, Set<String> supported, String name) {
        for (String key : o.keySet()) if (!supported.contains(key))
            throw new IllegalArgumentException("Unknown " + name + " field: " + key);
    }

    private record Effects(ResourceLocation startSound, ResourceLocation workSound,
            ResourceLocation stopSound, ResourceLocation breakSound, ResourceLocation startParticle,
            ResourceLocation workParticle, ResourceLocation stopParticle, ResourceLocation breakParticle,
            int interval) {
        private static final Effects EMPTY = new Effects(null, null, null, null,
                null, null, null, null, 20);
    }
}
