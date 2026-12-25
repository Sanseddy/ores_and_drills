package dev.drill.custom;

import com.google.gson.JsonObject;
import dev.world.block.DrillHitboxModel;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
    private static final Set<String> APPEARANCE_FIELDS =
            Set.of(
                    "model",
                    "texture",
                    "working_texture",
                    "render_type",
                    "animations",
                    "work_animation",
                    "idle_animation",
                    "startup_animation",
                    "stop_animation",
                    "animation_speed",
                    "collision",
                    "collision_geometry",
                    "collision_model",
                    "effects");

    /** Render pipeline requested for the whole GeckoLib model. */
    public enum RenderMode {
        SOLID("solid"),
        CUTOUT("cutout"),
        CUTOUT_MIPPED("cutout_mipped"),
        TRANSLUCENT("translucent");

        private final String id;

        RenderMode(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private static final Set<String> EFFECT_FIELDS =
            Set.of(
                    "start_sound",
                    "work_sound",
                    "stop_sound",
                    "break_sound",
                    "work_particle",
                    "start_particle",
                    "stop_particle",
                    "break_particle",
                    "interval");
    private static final CustomDrillAppearance EMPTY =
            new CustomDrillAppearance(
                    null,
                    null,
                    null,
                    RenderMode.CUTOUT,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    1.0F,
                    List.of(),
                    null,
                    Effects.EMPTY);

    private final ResourceLocation model;
    private final ResourceLocation texture;
    private final ResourceLocation workingTexture;
    private final RenderMode renderMode;
    private final ResourceLocation animations;
    private final RawAnimation workingAnimation;
    private final RawAnimation idleAnimation;
    private final RawAnimation idleOnlyAnimation;
    private final String workAnimationName;
    private final String idleAnimationName;
    private final String startupAnimationName;
    private final String stopAnimationName;
    private final float animationSpeed;
    private final List<CustomDrillComponents.BoneOverride> boneOverrides;
    private final VoxelShape[][][][] shapes;
    private final Effects effects;

    private CustomDrillAppearance(
            ResourceLocation model,
            ResourceLocation texture,
            ResourceLocation workingTexture,
            RenderMode renderMode,
            ResourceLocation animations,
            RawAnimation workingAnimation,
            RawAnimation idleAnimation,
            RawAnimation idleOnlyAnimation,
            String workAnimationName,
            String idleAnimationName,
            String startupAnimationName,
            String stopAnimationName,
            float animationSpeed,
            List<CustomDrillComponents.BoneOverride> boneOverrides,
            VoxelShape[][][][] shapes,
            Effects effects) {
        this.model = model;
        this.texture = texture;
        this.workingTexture = workingTexture;
        this.renderMode = renderMode;
        this.animations = animations;
        this.workingAnimation = workingAnimation;
        this.idleAnimation = idleAnimation;
        this.idleOnlyAnimation = idleOnlyAnimation;
        this.workAnimationName = workAnimationName;
        this.idleAnimationName = idleAnimationName;
        this.startupAnimationName = startupAnimationName;
        this.stopAnimationName = stopAnimationName;
        this.animationSpeed = animationSpeed;
        this.boneOverrides = List.copyOf(boneOverrides);
        this.shapes = shapes;
        this.effects = effects;
    }

    public static CustomDrillAppearance empty() {
        return EMPTY;
    }

    public ResourceLocation model() {
        return model;
    }

    public ResourceLocation texture() {
        return texture;
    }

    public ResourceLocation workingTexture() {
        return workingTexture;
    }

    public RenderMode renderMode() {
        return renderMode;
    }

    public ResourceLocation animations() {
        return animations;
    }

    public boolean modeled() {
        return model != null && texture != null;
    }

    public String workAnimationName() {
        return workAnimationName;
    }

    public String idleAnimationName() {
        return idleAnimationName;
    }

    public String startupAnimationName() {
        return startupAnimationName;
    }

    public String stopAnimationName() {
        return stopAnimationName;
    }

    public float animationSpeed() {
        return animationSpeed;
    }

    public List<CustomDrillComponents.BoneOverride> boneOverrides() {
        return boneOverrides;
    }

    public CustomDrillComponents.BoneOverride boneOverride(String bone) {
        for (var override : boneOverrides) if (override.bone().equals(bone)) return override;
        return null;
    }

    public RawAnimation workingAnimation() {
        return workingAnimation;
    }

    public RawAnimation idleAnimation() {
        return idleAnimation;
    }

    public RawAnimation idleOnlyAnimation() {
        return idleOnlyAnimation;
    }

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

    static RenderMode parseRenderMode(String raw, String label) {
        if (raw != null) {
            for (RenderMode mode : RenderMode.values()) {
                if (mode.id.equals(raw)) return mode;
            }
        }
        throw new IllegalArgumentException(
                label + " must be solid, cutout, cutout_mipped or translucent");
    }

    public static CustomDrillAppearance parse(
            ResourceLocation id, int width, int depth, int height, JsonObject o) {
        if (o.isEmpty()) return EMPTY;
        checkFields(o, APPEARANCE_FIELDS, "appearance");
        ResourceLocation model = resource(o, "model");
        ResourceLocation texture = resource(o, "texture");
        ResourceLocation workingTexture = resource(o, "working_texture");
        RenderMode renderMode = RenderMode.CUTOUT;
        if (o.has("render_type")) {
            if (model == null || texture == null)
                throw new IllegalArgumentException(
                        "appearance.render_type requires appearance.model and texture");
            renderMode = parseRenderMode(string(o, "render_type", ""), "appearance.render_type");
        }
        ResourceLocation animations = resource(o, "animations");
        if ((model == null) != (texture == null))
            throw new IllegalArgumentException("appearance.model and texture must be set together");
        if (workingTexture != null && model == null)
            throw new IllegalArgumentException("appearance.working_texture requires a model");
        String work = string(o, "work_animation", "");
        String idle = string(o, "idle_animation", "");
        String startup = string(o, "startup_animation", "");
        String stop = string(o, "stop_animation", "");
        if ((!work.isEmpty() || !idle.isEmpty() || !startup.isEmpty() || !stop.isEmpty())
                && (model == null || animations == null))
            throw new IllegalArgumentException(
                    "Animation names require an animation file and model");
        float animationSpeed = 1.0F;
        if (o.has("animation_speed")) {
            var value = o.get("animation_speed");
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
                throw new IllegalArgumentException("appearance.animation_speed must be a number");
            double parsed = value.getAsDouble();
            if (!Double.isFinite(parsed) || parsed < 0.1D || parsed > 10.0D)
                throw new IllegalArgumentException(
                        "appearance.animation_speed must be within 0.1..10");
            animationSpeed = (float) parsed;
        }
        String collision = string(o, "collision", "solid");
        VoxelShape[][][][] shapes = null;
        switch (collision) {
            case "solid" -> {}
            case "model" -> {
                if (model == null || !o.has("collision_geometry"))
                    throw new IllegalArgumentException(
                            "Model collision requires appearance.model and server"
                                    + " collision_geometry or collision_model");
                JsonObject geometry = GsonHelper.getAsJsonObject(o, "collision_geometry");
                if (geometry.toString().getBytes(StandardCharsets.UTF_8).length
                        > MAX_GEOMETRY_CHARS)
                    throw new IllegalArgumentException(
                            "Collision geometry exceeds 32768 UTF-8 bytes");
                try {
                    shapes = compileShapes(geometry, width, depth, height);
                } catch (RuntimeException | IOException ex) {
                    throw new IllegalArgumentException(
                            "Invalid collision geometry for " + id + ": " + ex.getMessage(), ex);
                }
            }
            default ->
                    throw new IllegalArgumentException(
                            "appearance.collision must be solid or model");
        }
        JsonObject effects =
                o.has("effects") ? GsonHelper.getAsJsonObject(o, "effects") : new JsonObject();
        return create(
                model,
                texture,
                workingTexture,
                renderMode,
                animations,
                work,
                idle,
                startup,
                stop,
                animationSpeed,
                List.of(),
                shapes,
                parseEffects(effects));
    }

    private static CustomDrillAppearance create(
            ResourceLocation model,
            ResourceLocation texture,
            ResourceLocation workingTexture,
            RenderMode renderMode,
            ResourceLocation animations,
            String work,
            String idle,
            String startup,
            String stop,
            float animationSpeed,
            List<CustomDrillComponents.BoneOverride> bones,
            VoxelShape[][][][] shapes,
            Effects effects) {
        String workName = work == null || work.isEmpty() ? null : work;
        String idleName = idle == null || idle.isEmpty() ? null : idle;
        String startupName = startup == null || startup.isEmpty() ? null : startup;
        String stopName = stop == null || stop.isEmpty() ? null : stop;
        return new CustomDrillAppearance(
                model,
                texture,
                workingTexture,
                renderMode,
                animations,
                chain(startupName, workName),
                chain(stopName, idleName),
                loop(idleName),
                workName,
                idleName,
                startupName,
                stopName,
                animationSpeed,
                bones,
                shapes,
                effects);
    }

    /**
     * Resolves a component visual override over this base appearance without changing collision.
     */
    CustomDrillAppearance withVisual(
            ResourceLocation model,
            ResourceLocation texture,
            ResourceLocation workingTexture,
            RenderMode renderMode,
            ResourceLocation animations,
            String work,
            String idle,
            String startup,
            String stop,
            float animationSpeed,
            List<CustomDrillComponents.BoneOverride> bones) {
        return create(
                model,
                texture,
                workingTexture,
                renderMode,
                animations,
                work,
                idle,
                startup,
                stop,
                animationSpeed,
                bones,
                shapes,
                effects);
    }

    /** Deterministic signature of all visual fields for component refresh comparisons. */
    String visualSignature() {
        StringBuilder builder = new StringBuilder();
        append(builder, model);
        append(builder, texture);
        append(builder, workingTexture);
        builder.append(renderMode.id()).append('|');
        append(builder, animations);
        append(builder, workAnimationName);
        append(builder, idleAnimationName);
        append(builder, startupAnimationName);
        append(builder, stopAnimationName);
        builder.append(Float.floatToIntBits(animationSpeed)).append('|');
        for (var bone : boneOverrides) {
            builder.append(bone.bone())
                    .append(':')
                    .append(bone.hide())
                    .append(',')
                    .append(Float.floatToIntBits(bone.scaleX()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.scaleY()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.scaleZ()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.translateX()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.translateY()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.translateZ()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.rotateX()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.rotateY()))
                    .append(',')
                    .append(Float.floatToIntBits(bone.rotateZ()))
                    .append(';');
        }
        return builder.toString();
    }

    private static void append(StringBuilder builder, String value) {
        builder.append(value == null ? "" : value).append('|');
    }

    private static void append(StringBuilder builder, ResourceLocation value) {
        builder.append(value == null ? "" : value).append('|');
    }

    net.minecraft.nbt.CompoundTag saveVisualSync() {
        var tag = new net.minecraft.nbt.CompoundTag();
        put(tag, "Model", model);
        put(tag, "Texture", texture);
        put(tag, "WorkingTexture", workingTexture);
        tag.putString("RenderType", renderMode.id());
        put(tag, "Animations", animations);
        put(tag, "Work", workAnimationName);
        put(tag, "Idle", idleAnimationName);
        put(tag, "Startup", startupAnimationName);
        put(tag, "Stop", stopAnimationName);
        tag.putFloat("AnimationSpeed", animationSpeed);
        var bones = new net.minecraft.nbt.ListTag();
        for (var bone : boneOverrides) {
            var b = new net.minecraft.nbt.CompoundTag();
            b.putString("Bone", bone.bone());
            b.putBoolean("Hide", bone.hide());
            b.putFloat("SX", bone.scaleX());
            b.putFloat("SY", bone.scaleY());
            b.putFloat("SZ", bone.scaleZ());
            b.putFloat("TX", bone.translateX());
            b.putFloat("TY", bone.translateY());
            b.putFloat("TZ", bone.translateZ());
            b.putFloat("RX", bone.rotateX());
            b.putFloat("RY", bone.rotateY());
            b.putFloat("RZ", bone.rotateZ());
            bones.add(b);
        }
        tag.put("Bones", bones);
        return tag;
    }

    static CustomDrillAppearance applyVisualSync(
            CustomDrillAppearance base, net.minecraft.nbt.CompoundTag tag) {
        if (tag == null || !tag.contains("AnimationSpeed")) return base;
        ResourceLocation model = readResource(tag, "Model");
        ResourceLocation texture = readResource(tag, "Texture");
        ResourceLocation workingTexture = readResource(tag, "WorkingTexture");
        RenderMode renderMode = base.renderMode();
        if (tag.contains("RenderType", net.minecraft.nbt.Tag.TAG_STRING)) {
            try {
                renderMode =
                        parseRenderMode(tag.getString("RenderType"), "ResolvedVisual.RenderType");
            } catch (IllegalArgumentException ignored) {
                // Keep the server-owned base mode if a malformed client update arrives.
            }
        }
        ResourceLocation animations = readResource(tag, "Animations");
        List<CustomDrillComponents.BoneOverride> bones = new java.util.ArrayList<>();
        var list = tag.getList("Bones", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), 32); i++) {
            var b = list.getCompound(i);
            try {
                bones.add(
                        new CustomDrillComponents.BoneOverride(
                                b.getString("Bone"),
                                b.getBoolean("Hide"),
                                b.getFloat("SX"),
                                b.getFloat("SY"),
                                b.getFloat("SZ"),
                                b.getFloat("TX"),
                                b.getFloat("TY"),
                                b.getFloat("TZ"),
                                b.getFloat("RX"),
                                b.getFloat("RY"),
                                b.getFloat("RZ")));
            } catch (IllegalArgumentException ignored) {
                // Drop only the malformed bone override; the model still renders safely.
            }
        }
        return base.withVisual(
                model,
                texture,
                workingTexture,
                renderMode,
                animations,
                readName(tag, "Work"),
                readName(tag, "Idle"),
                readName(tag, "Startup"),
                readName(tag, "Stop"),
                tag.getFloat("AnimationSpeed"),
                bones);
    }

    private static void put(net.minecraft.nbt.CompoundTag tag, String key, ResourceLocation id) {
        if (id != null) tag.putString(key, id.toString());
    }

    private static void put(net.minecraft.nbt.CompoundTag tag, String key, String value) {
        if (value != null) tag.putString(key, value);
    }

    private static ResourceLocation readResource(net.minecraft.nbt.CompoundTag tag, String key) {
        String raw = tag.getString(key);
        if (raw.isEmpty() || raw.length() > 160) return null;
        ResourceLocation id = ResourceLocation.tryParse(raw);
        return id == null || id.getPath().contains("..") ? null : id;
    }

    private static String readName(net.minecraft.nbt.CompoundTag tag, String key) {
        String raw = tag.getString(key);
        return raw.isEmpty() || raw.length() > 80 ? null : raw;
    }

    private static RawAnimation chain(String prefix, String loop) {
        boolean hasPrefix = prefix != null && !prefix.isEmpty();
        boolean hasLoop = loop != null && !loop.isEmpty();
        if (!hasPrefix && !hasLoop) return null;
        RawAnimation animation = RawAnimation.begin();
        if (hasPrefix) animation = animation.thenPlay(prefix);
        if (hasLoop) animation = animation.thenLoop(loop);
        return animation;
    }

    private static VoxelShape[][][][] compileShapes(JsonObject geometry, int w, int d, int h)
            throws IOException {
        var north = DrillHitboxModel.compileCustom(geometry, w, d, h);
        VoxelShape[][][][] oriented = new VoxelShape[4][w][h][d];
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int index = side.get2DDataValue();
            for (int x = 0; x < w; x++)
                for (int y = 0; y < h; y++)
                    for (int z = 0; z < d; z++)
                        oriented[index][x][y][z] = DrillHitboxModel.rotateY(north[x][y][z], side);
        }
        return oriented;
    }

    public VoxelShape shape(Direction front, int x, int y, int z) {
        if (shapes == null || front.getAxis().isVertical()) return Shapes.block();
        var body = shapes[front.get2DDataValue()];
        if (x < 0
                || x >= body.length
                || y < 0
                || y >= body[x].length
                || z < 0
                || z >= body[x][y].length) return Shapes.block();
        return body[x][y][z];
    }

    private static RawAnimation loop(String name) {
        return name == null || name.isEmpty() ? null : RawAnimation.begin().thenLoop(name);
    }

    public static void registerAnimations(
            CustomDrillEntity drill, AnimatableManager.ControllerRegistrar controllers) {
        AnimationController<CustomDrillEntity> controller =
                new AnimationController<>(
                        drill,
                        "custom_drill",
                        0,
                        state -> {
                            CustomDrillAppearance appearance = drill.effectiveRenderAppearance();
                            RawAnimation animation;
                            if (drill.working()) {
                                drill.noteWorkingAnimation();
                                animation = appearance.workingAnimation();
                            } else {
                                animation =
                                        drill.animationEverWorked()
                                                ? appearance.idleAnimation()
                                                : appearance.idleOnlyAnimation();
                            }
                            return animation == null
                                    ? PlayState.STOP
                                    : state.setAndContinue(animation);
                        });
        controller.setAnimationSpeedHandler(
                entity -> (double) entity.appearance().animationSpeed());
        controllers.add(controller);
    }

    public static void playWorkEffects(
            ServerLevel level,
            BlockPos pos,
            CustomDrillAppearance appearance,
            boolean previouslyWorking,
            boolean working) {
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

    static void playBreakEffects(
            ServerLevel level, BlockPos pos, CustomDrillAppearance appearance) {
        sound(level, pos, appearance.effects.breakSound());
        particle(level, pos, appearance.effects.breakParticle());
    }

    private static void sound(ServerLevel level, BlockPos pos, ResourceLocation id) {
        if (id == null) return;
        var sound =
                BuiltInRegistries.SOUND_EVENT
                        .getOptional(id)
                        .orElseGet(() -> SoundEvent.createVariableRangeEvent(id));
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private static void particle(ServerLevel level, BlockPos pos, ResourceLocation id) {
        if (id == null) return;
        if (BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null)
                instanceof SimpleParticleType p)
            level.sendParticles(
                    p,
                    pos.getX() + 0.5D,
                    pos.getY() + 1.0D,
                    pos.getZ() + 0.5D,
                    3,
                    0.22,
                    0.14,
                    0.22,
                    0.02);
    }

    private static Effects parseEffects(JsonObject o) {
        if (o.isEmpty()) return Effects.EMPTY;
        checkFields(o, EFFECT_FIELDS, "appearance.effects");
        int interval =
                o.has("interval")
                        ? o.getAsJsonPrimitive("interval").getAsBigDecimal().intValueExact()
                        : 20;
        if (interval < 4 || interval > 1200)
            throw new IllegalArgumentException("appearance.effects.interval must be in [4, 1200]");
        return new Effects(
                resource(o, "start_sound"),
                resource(o, "work_sound"),
                resource(o, "stop_sound"),
                resource(o, "break_sound"),
                resource(o, "start_particle"),
                resource(o, "work_particle"),
                resource(o, "stop_particle"),
                resource(o, "break_particle"),
                interval);
    }

    private static ResourceLocation resource(JsonObject o, String name) {
        if (!o.has(name)) return null;
        String raw = string(o, name, "");
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null
                || raw.isEmpty()
                || id.getPath().length() > 160
                || id.getPath().contains(".."))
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
        for (String key : o.keySet())
            if (!supported.contains(key))
                throw new IllegalArgumentException("Unknown " + name + " field: " + key);
    }

    private record Effects(
            ResourceLocation startSound,
            ResourceLocation workSound,
            ResourceLocation stopSound,
            ResourceLocation breakSound,
            ResourceLocation startParticle,
            ResourceLocation workParticle,
            ResourceLocation stopParticle,
            ResourceLocation breakParticle,
            int interval) {
        private static final Effects EMPTY =
                new Effects(null, null, null, null, null, null, null, null, 20);
    }
}
