package dev.drill.custom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.drill.custom.CustomDrillProfiles.Profile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Unified installable component model for KubeJS drills.
 *
 * <p>Both removable head/module slot items and direct block upgrades are described by the same
 * immutable descriptor. Effects are additive percentages combined in a documented order; visual
 * fields are resolved independently by {@code visual.priority} (higher wins) with component key as
 * the deterministic tie-breaker. No Java code knows any specific pack item or component ID.
 */
public final class CustomDrillComponents {
    private static final int MAX_COMPONENTS = 64;
    private static final int MAX_SLOTS_PER_TYPE = 6;
    private static final int MAX_BONES = 32;

    enum SlotType {
        HEAD,
        MODULE;

        static SlotType parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "head", "tip" -> HEAD;
                case "module" -> MODULE;
                default ->
                        throw new IllegalArgumentException("Unknown component slot type: " + raw);
            };
        }

        String id() {
            return this == HEAD ? "head" : "module";
        }
    }

    enum InstallMode {
        SLOT,
        APPLY;

        static InstallMode parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "slot" -> SLOT;
                case "apply" -> APPLY;
                default ->
                        throw new IllegalArgumentException(
                                "Unknown component install mode: " + raw);
            };
        }
    }

    record SlotLayout(int headSlots, int moduleSlots) {
        SlotLayout {
            if (headSlots < 0
                    || headSlots > MAX_SLOTS_PER_TYPE
                    || moduleSlots < 0
                    || moduleSlots > MAX_SLOTS_PER_TYPE) {
                throw new IllegalArgumentException(
                        "Component slot counts must be within 0.." + MAX_SLOTS_PER_TYPE);
            }
        }

        int total() {
            return headSlots + moduleSlots;
        }

        int count(SlotType type) {
            return type == SlotType.HEAD ? headSlots : moduleSlots;
        }

        SlotType slotType(int combinedIndex) {
            if (combinedIndex < 0 || combinedIndex >= total())
                throw new IndexOutOfBoundsException("Invalid component slot " + combinedIndex);
            return combinedIndex < headSlots ? SlotType.HEAD : SlotType.MODULE;
        }

        int combinedIndex(SlotType type, int typeIndex) {
            if (typeIndex < 0 || typeIndex >= count(type))
                throw new IndexOutOfBoundsException("Invalid " + type.id() + " slot " + typeIndex);
            return type == SlotType.HEAD ? typeIndex : headSlots + typeIndex;
        }
    }

    record Bounds(Set<ResourceLocation> dimensions, int minY, int maxY) {
        static final Bounds UNBOUNDED = new Bounds(Set.of(), -2048, 2048);

        Bounds {
            dimensions = Set.copyOf(dimensions);
            if (minY < -2048 || maxY > 2048 || minY > maxY)
                throw new IllegalArgumentException("Invalid component height bounds");
        }

        boolean allows(Level level, BlockPos pos) {
            if (level == null || pos == null) return true;
            if (!dimensions.isEmpty() && !dimensions.contains(level.dimension().location()))
                return false;
            return pos.getY() >= minY && pos.getY() <= maxY;
        }
    }

    /** Additive percentage deltas; every key is optional and defaults to zero. */
    record Effects(int speed, int energy, int fuel, int productivity, int kineticLoad) {
        static final Effects ZERO = new Effects(0, 0, 0, 0, 0);

        Effects {
            if (speed < -90
                    || speed > 300
                    || energy < -90
                    || energy > 300
                    || fuel < -90
                    || fuel > 300
                    || productivity < -90
                    || productivity > 400
                    || kineticLoad < -90
                    || kineticLoad > 300)
                throw new IllegalArgumentException("Component effect outside supported range");
        }

        Effects plus(Effects other) {
            return new Effects(
                    speed + other.speed,
                    energy + other.energy,
                    fuel + other.fuel,
                    productivity + other.productivity,
                    kineticLoad + other.kineticLoad);
        }

        Effects scaled(int count) {
            return new Effects(
                    speed * count,
                    energy * count,
                    fuel * count,
                    productivity * count,
                    kineticLoad * count);
        }
    }

    public record BoneOverride(
            String bone,
            boolean hide,
            float scaleX,
            float scaleY,
            float scaleZ,
            float translateX,
            float translateY,
            float translateZ,
            float rotateX,
            float rotateY,
            float rotateZ) {
        public BoneOverride {
            if (bone == null || !bone.matches("[a-zA-Z0-9_.-]{1,64}"))
                throw new IllegalArgumentException("Invalid bone name: " + bone);
        }
    }

    /** Partial visual patch. {@code null} means "not specified; keep the lower layer". */
    record Visual(
            int priority,
            ResourceLocation model,
            ResourceLocation texture,
            ResourceLocation workingTexture,
            CustomDrillAppearance.RenderMode renderMode,
            ResourceLocation animations,
            String workAnimation,
            String idleAnimation,
            String startupAnimation,
            String stopAnimation,
            Float animationSpeed,
            List<BoneOverride> bones) {
        Visual {
            bones = List.copyOf(bones);
        }

        boolean hasPatch() {
            return model != null
                    || texture != null
                    || workingTexture != null
                    || renderMode != null
                    || animations != null
                    || workAnimation != null
                    || idleAnimation != null
                    || startupAnimation != null
                    || stopAnimation != null
                    || animationSpeed != null
                    || !bones.isEmpty();
        }
    }

    record Definition(
            String key,
            ResourceLocation item,
            InstallMode mode,
            SlotType slotType,
            int maxInstalled,
            int minRecipeLevel,
            int maxRecipeLevel,
            Set<String> requires,
            Set<String> incompatible,
            Bounds bounds,
            Effects effects,
            Visual visual,
            String tooltip) {
        Definition {
            requires = Set.copyOf(requires);
            incompatible = Set.copyOf(incompatible);
        }
    }

    record Definitions(
            SlotLayout slots,
            Map<String, Definition> byKey,
            Map<ResourceLocation, Definition> byItem) {
        static final Definitions EMPTY = new Definitions(new SlotLayout(0, 0), Map.of(), Map.of());
    }

    record Instance(
            String key,
            Definition definition,
            int copies,
            Effects effects,
            Visual visual,
            int order) {}

    record Resolution(
            List<Instance> instances,
            Effects effects,
            CustomDrillAppearance appearance,
            String visualSignature,
            List<String> tooltips,
            Set<String> activeKeys) {
        static final Resolution EMPTY =
                new Resolution(
                        List.of(),
                        Effects.ZERO,
                        CustomDrillAppearance.empty(),
                        "",
                        List.of(),
                        Set.of());
    }

    private CustomDrillComponents() {}

    static Definitions parse(
            JsonObject root, int legacyModuleSlots, CustomDrillAppearance baseAppearance) {
        SlotLayout slots;
        JsonObject slotObject =
                root.has("component_slots")
                        ? object(root.get("component_slots"), "component_slots")
                        : null;
        if (slotObject != null) {
            keys(slotObject, "head", "tip", "module");
            int modules =
                    slotObject.has("module")
                            ? number(slotObject, "module", 0, 0, MAX_SLOTS_PER_TYPE)
                            : legacyModuleSlots;
            if (slotObject.has("module")
                    && modules != legacyModuleSlots
                    && root.has("modules")
                    && GsonHelperCompat.hasObjectField(root, "modules", "slots")) {
                throw new IllegalArgumentException(
                        "component_slots.module conflicts with modules.slots");
            }
            int heads = 0;
            if (slotObject.has("head"))
                heads = number(slotObject, "head", 0, 0, MAX_SLOTS_PER_TYPE);
            if (slotObject.has("tip")) {
                int tip = number(slotObject, "tip", 0, 0, MAX_SLOTS_PER_TYPE);
                if (slotObject.has("head") && tip != heads)
                    throw new IllegalArgumentException("component_slots.head conflicts with tip");
                heads = tip;
            }
            slots = new SlotLayout(heads, modules);
        } else {
            slots = new SlotLayout(0, legacyModuleSlots);
        }

        if (!root.has("components")) return new Definitions(slots, Map.of(), Map.of());
        JsonObject componentObject = object(root.get("components"), "components");
        if (componentObject.size() > MAX_COMPONENTS)
            throw new IllegalArgumentException("Too many component definitions");
        Map<String, Definition> byKey = new LinkedHashMap<>();
        Map<ResourceLocation, Definition> byItem = new LinkedHashMap<>();
        for (var entry : componentObject.entrySet()) {
            String key = entry.getKey();
            if (!key.matches("[a-z0-9_]{1,32}"))
                throw new IllegalArgumentException("Invalid component key: " + key);
            JsonObject o = object(entry.getValue(), "components." + key);
            keys(
                    o,
                    "item",
                    "mode",
                    "slot",
                    "max_installed",
                    "requires",
                    "incompatible",
                    "conditions",
                    "min_recipe_level",
                    "max_recipe_level",
                    "effects",
                    "visual",
                    "tooltip");
            ResourceLocation item =
                    resource(requireString(o, "item", 160), "components." + key + ".item");
            InstallMode mode = InstallMode.parse(string(o, "mode", "slot", 16));
            SlotType slotType = null;
            if (mode == InstallMode.SLOT) {
                slotType = SlotType.parse(string(o, "slot", "module", 16));
            } else if (o.has("slot")) {
                throw new IllegalArgumentException("Direct component cannot declare a slot type");
            }
            int maxInstalled = number(o, "max_installed", 1, 1, 64);
            int minLevel = number(o, "min_recipe_level", 1, 1, 100);
            int maxLevel = number(o, "max_recipe_level", 100, 1, 100);
            if (minLevel > maxLevel)
                throw new IllegalArgumentException("min_recipe_level exceeds max_recipe_level");
            Set<String> requires = stringSet(o, "requires", 16);
            Set<String> incompatible = stringSet(o, "incompatible", 16);
            if (!Collections.disjoint(requires, incompatible))
                throw new IllegalArgumentException(
                        "Component both requires and conflicts with a component");
            Bounds bounds =
                    o.has("conditions")
                            ? parseBounds(object(o.get("conditions"), "conditions"))
                            : Bounds.UNBOUNDED;
            Effects effects =
                    o.has("effects")
                            ? parseEffects(object(o.get("effects"), "effects"))
                            : Effects.ZERO;
            Visual visual = o.has("visual") ? parseVisual(object(o.get("visual"), "visual")) : null;
            String tooltip = string(o, "tooltip", "", 160);
            Definition def =
                    new Definition(
                            key,
                            item,
                            mode,
                            slotType,
                            maxInstalled,
                            minLevel,
                            maxLevel,
                            requires,
                            incompatible,
                            bounds,
                            effects,
                            visual,
                            tooltip);
            byKey.put(key, def);
            if (byItem.put(item, def) != null)
                throw new IllegalArgumentException("Duplicate component item: " + item);
        }
        for (Definition def : byKey.values()) {
            if (def.mode == InstallMode.SLOT && slots.count(def.slotType) == 0)
                throw new IllegalArgumentException(
                        "Component " + def.key + " needs a " + def.slotType.id() + " slot");
            for (String required : def.requires) {
                if (required.equals(def.key) || !byKey.containsKey(required))
                    throw new IllegalArgumentException(
                            "Component " + def.key + " requires unknown component " + required);
            }
            for (String conflict : def.incompatible) {
                if (conflict.equals(def.key) || !byKey.containsKey(conflict))
                    throw new IllegalArgumentException(
                            "Component "
                                    + def.key
                                    + " conflicts with unknown component "
                                    + conflict);
            }
            if (def.visual != null
                    && def.visual.hasPatch()
                    && (def.visual.workAnimation != null && !def.visual.workAnimation.isEmpty()
                            || def.visual.idleAnimation != null
                                    && !def.visual.idleAnimation.isEmpty()
                            || def.visual.startupAnimation != null
                                    && !def.visual.startupAnimation.isEmpty()
                            || def.visual.stopAnimation != null
                                    && !def.visual.stopAnimation.isEmpty())
                    && def.visual.animations == null
                    && (baseAppearance == null || baseAppearance.animations() == null)) {
                throw new IllegalArgumentException(
                        "Component " + def.key + " animation names need appearance.animations");
            }
        }
        return new Definitions(slots, Map.copyOf(byKey), Map.copyOf(byItem));
    }

    static Effects parseEffects(JsonObject o) {
        keys(o, "speed", "energy", "fuel", "productivity", "kinetic_load");
        return new Effects(
                number(o, "speed", 0, -90, 300),
                number(o, "energy", 0, -90, 300),
                number(o, "fuel", 0, -90, 300),
                number(o, "productivity", 0, -90, 400),
                number(o, "kinetic_load", 0, -90, 300));
    }

    static Visual parseVisual(JsonObject o) {
        keys(
                o,
                "priority",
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
                "bones");
        int priority = number(o, "priority", 0, -1000, 1000);
        ResourceLocation model = optionalResource(o, "model");
        ResourceLocation texture = optionalResource(o, "texture");
        ResourceLocation workingTexture = optionalResource(o, "working_texture");
        CustomDrillAppearance.RenderMode renderMode = null;
        if (o.has("render_type")) {
            renderMode =
                    CustomDrillAppearance.parseRenderMode(
                            requireString(o, "render_type", 32), "visual.render_type");
        }
        ResourceLocation animations = optionalResource(o, "animations");
        String work = optionalAnimationName(o, "work_animation");
        String idle = optionalAnimationName(o, "idle_animation");
        String startup = optionalAnimationName(o, "startup_animation");
        String stop = optionalAnimationName(o, "stop_animation");
        Float speed = null;
        if (o.has("animation_speed")) {
            JsonPrimitive p = primitiveNumber(o.get("animation_speed"), "animation_speed");
            double value = p.getAsDouble();
            if (!Double.isFinite(value) || value < 0.1D || value > 10.0D)
                throw new IllegalArgumentException("animation_speed must be within 0.1..10");
            speed = (float) value;
        }
        List<BoneOverride> bones = new ArrayList<>();
        if (o.has("bones")) {
            JsonArray array = array(o, "bones", MAX_BONES);
            Set<String> seen = new HashSet<>();
            for (JsonElement element : array) {
                JsonObject b = object(element, "bones entry");
                keys(b, "bone", "hide", "scale", "translate", "rotate");
                String bone = requireString(b, "bone", 64);
                if (!seen.add(bone))
                    throw new IllegalArgumentException("Duplicate visual bone override: " + bone);
                boolean hide = bool(b, "hide", false);
                float[] scale = vector(b, "scale", 1.0F, 0.0F, 64.0F);
                float[] translate = vector(b, "translate", 0.0F, -1024.0F, 1024.0F);
                float[] rotate = vector(b, "rotate", 0.0F, -3600.0F, 3600.0F);
                bones.add(
                        new BoneOverride(
                                bone,
                                hide,
                                scale[0],
                                scale[1],
                                scale[2],
                                translate[0],
                                translate[1],
                                translate[2],
                                rotate[0],
                                rotate[1],
                                rotate[2]));
            }
        }
        return new Visual(
                priority,
                model,
                texture,
                workingTexture,
                renderMode,
                animations,
                work,
                idle,
                startup,
                stop,
                speed,
                List.copyOf(bones));
    }

    private static Bounds parseBounds(JsonObject o) {
        keys(o, "dimensions", "min_y", "max_y");
        Set<ResourceLocation> dimensions = new HashSet<>();
        for (JsonElement entry : array(o, "dimensions", 32))
            dimensions.add(resource(primitiveString(entry, "dimension", 160), "dimension"));
        int minY = number(o, "min_y", -2048, -2048, 2048);
        int maxY = number(o, "max_y", 2048, minY, 2048);
        return new Bounds(dimensions, minY, maxY);
    }

    static Definition applyDefinition(Profile profile, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Definition def =
                profile.components().byItem().get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        return def != null && def.mode == InstallMode.APPLY ? def : null;
    }

    static Definition slotDefinition(Profile profile, SlotType slotType, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Definition def =
                profile.components().byItem().get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        return def != null && def.mode == InstallMode.SLOT && def.slotType == slotType ? def : null;
    }

    static boolean hasComponentDefinitions(Profile profile) {
        return !profile.components().byKey().isEmpty();
    }

    static boolean canApplyDirect(
            Profile profile,
            Definition def,
            ItemStackHandler slots,
            Map<String, Integer> direct,
            Level level,
            BlockPos pos) {
        if (def == null || def.mode != InstallMode.APPLY) return false;
        if (!eligibleAt(profile, def, level, pos)) return false;
        int installed = direct.getOrDefault(def.key, 0);
        if (installed >= def.maxInstalled) return false;
        Set<String> present = installedKeys(profile, slots, direct);
        if (!present.containsAll(def.requires)) return false;
        for (String key : present)
            if (def.incompatible.contains(key) || conflicts(profile, key, def.key)) return false;
        return true;
    }

    static boolean canInstallSlot(
            Profile profile,
            int combinedSlot,
            ItemStack stack,
            ItemStackHandler slots,
            Map<String, Integer> direct,
            Level level,
            BlockPos pos) {
        if (stack.isEmpty()) return true;
        SlotLayout layout = profile.components().slots();
        if (combinedSlot < 0 || combinedSlot >= layout.total()) return false;
        SlotType type = layout.slotType(combinedSlot);
        Definition def = slotDefinition(profile, type, stack);
        if (def == null) {
            Definition any =
                    profile.components()
                            .byItem()
                            .get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
            return any == null
                    && type == SlotType.MODULE
                    && profile.options().modules().effect(stack) != null;
        }
        if (!eligibleAt(profile, def, level, pos)) return false;
        Set<String> presentWithSlot = installedKeys(profile, slots, direct);
        // This slot's current item is replaced by the candidate.
        String replacedKey =
                keyForStack(
                        profile, layout.slotType(combinedSlot), slots.getStackInSlot(combinedSlot));
        Set<String> present = new HashSet<>(presentWithSlot);
        if (replacedKey != null) present.remove(replacedKey);
        if (!present.containsAll(def.requires)) return false;
        for (String key : present)
            if (!key.equals(def.key)
                    && (def.incompatible.contains(key) || conflicts(profile, key, def.key)))
                return false;
        int existingCopies = countInstalledKey(profile, slots, direct, def.key, combinedSlot);
        return existingCopies < def.maxInstalled;
    }

    static String keyForStack(Profile profile, SlotType slotType, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Definition def = slotDefinition(profile, slotType, stack);
        if (def != null) return def.key;
        if (profile.components()
                .byItem()
                .containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return null;
        if (slotType == SlotType.MODULE && profile.options().modules().effect(stack) != null)
            return "legacy:" + BuiltInRegistries.ITEM.getKey(stack.getItem());
        return null;
    }

    private static int countInstalledKey(
            Profile profile,
            ItemStackHandler slots,
            Map<String, Integer> direct,
            String key,
            int ignoreSlot) {
        int count = direct.getOrDefault(key, 0);
        SlotLayout layout = profile.components().slots();
        for (int i = 0; i < Math.min(layout.total(), slots.getSlots()); i++) {
            if (i == ignoreSlot) continue;
            ItemStack stack = slots.getStackInSlot(i);
            if (key.equals(keyForStack(profile, layout.slotType(i), stack))) count++;
        }
        return count;
    }

    private static Set<String> installedKeys(
            Profile profile, ItemStackHandler slots, Map<String, Integer> direct) {
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(direct.keySet());
        SlotLayout layout = profile.components().slots();
        for (int i = 0; i < Math.min(layout.total(), slots.getSlots()); i++) {
            String key = keyForStack(profile, layout.slotType(i), slots.getStackInSlot(i));
            if (key != null) keys.add(key);
        }
        return keys;
    }

    private static boolean conflicts(Profile profile, String installedKey, String candidateKey) {
        Definition other = profile.components().byKey().get(installedKey);
        if (other == null) return false;
        return other.incompatible.contains(candidateKey);
    }

    static void sanitizeDirect(Profile profile, Map<String, Integer> direct) {
        var iterator = direct.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Definition def = profile.components().byKey().get(entry.getKey());
            if (def == null || def.mode != InstallMode.APPLY) {
                iterator.remove();
                continue;
            }
            int value = entry.getValue() == null ? 0 : entry.getValue();
            value = Math.clamp(value, 0, def.maxInstalled);
            if (value == 0) iterator.remove();
            else entry.setValue(value);
        }
    }

    static boolean eligibleAt(Profile profile, Definition def, Level level, BlockPos pos) {
        return def.bounds.allows(level, pos)
                && profile.tier().recipeLevel() >= def.minRecipeLevel
                && profile.tier().recipeLevel() <= def.maxRecipeLevel;
    }

    static Resolution resolve(
            Profile profile,
            ItemStackHandler slots,
            Map<String, Integer> direct,
            Level level,
            BlockPos pos) {
        SlotLayout layout = profile.components().slots();
        List<Candidate> directCandidates = new ArrayList<>();
        for (String key : direct.keySet().stream().sorted().toList()) {
            Definition def = profile.components().byKey().get(key);
            if (def == null || def.mode != InstallMode.APPLY) continue;
            int count = Math.clamp(direct.getOrDefault(key, 0), 0, def.maxInstalled);
            if (count > 0) directCandidates.add(new Candidate(def, count));
        }
        List<Candidate> ordered = new ArrayList<>();
        Map<String, Candidate> groups = new LinkedHashMap<>();
        int order = 0;
        for (Candidate candidate : directCandidates) {
            Candidate group = new Candidate(candidate.definition, candidate.copies);
            groups.put(candidate.definition.key, group);
        }
        List<Instance> legacy = new ArrayList<>();
        for (int i = 0; i < Math.min(layout.total(), slots.getSlots()); i++) {
            ItemStack stack = slots.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            SlotType type = layout.slotType(i);
            Definition def = slotDefinition(profile, type, stack);
            if (def != null) {
                Candidate existing = groups.get(def.key);
                if (existing == null) {
                    groups.put(def.key, new Candidate(def, 1));
                } else {
                    existing.copies = Math.min(def.maxInstalled, existing.copies + 1);
                }
                continue;
            }
            if (def == null) {
                Definition any =
                        profile.components()
                                .byItem()
                                .get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                if (any != null) continue;
                CustomDrillRuntime.Effects legacyEffect =
                        type == SlotType.MODULE ? profile.options().modules().effect(stack) : null;
                if (legacyEffect != null) {
                    String key =
                            "legacy:" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + "@" + i;
                    legacy.add(
                            new Instance(
                                    key,
                                    null,
                                    1,
                                    new Effects(
                                            legacyEffect.speed(),
                                            legacyEffect.energy(),
                                            0,
                                            legacyEffect.productivity(),
                                            0),
                                    null,
                                    order++));
                }
                continue;
            }
            Candidate existing = groups.get(def.key);
            if (existing == null) {
                groups.put(def.key, new Candidate(def, 1));
            } else {
                existing.copies = Math.min(def.maxInstalled, existing.copies + 1);
            }
        }
        Map<String, Instance> kept = new LinkedHashMap<>();
        for (Candidate candidate : groups.values()) {
            Definition def = candidate.definition;
            if (!eligibleAt(profile, def, level, pos)) continue;
            boolean conflict = false;
            for (String activeKey : kept.keySet()) {
                if (def.incompatible.contains(activeKey)) {
                    conflict = true;
                    break;
                }
                Definition active = profile.components().byKey().get(activeKey);
                if (active != null && active.incompatible.contains(def.key)) {
                    conflict = true;
                    break;
                }
            }
            if (conflict) continue;
            int copies = Math.min(candidate.copies, def.maxInstalled);
            if (copies <= 0) continue;
            kept.put(
                    def.key,
                    new Instance(
                            def.key, def, copies, def.effects.scaled(copies), def.visual, order++));
        }
        boolean changed;
        do {
            changed = false;
            var iterator = kept.entrySet().iterator();
            while (iterator.hasNext()) {
                Definition def = iterator.next().getValue().definition;
                if (!kept.keySet().containsAll(def.requires)) {
                    iterator.remove();
                    changed = true;
                }
            }
        } while (changed);

        List<Instance> active = new ArrayList<>();
        for (Instance instance : kept.values()) active.add(instance);
        active.addAll(legacy);
        active.sort(
                (left, right) -> {
                    if ((left.definition == null) != (right.definition == null))
                        return left.definition == null ? 1 : -1;
                    return Integer.compare(left.order, right.order);
                });

        Effects total = Effects.ZERO;
        List<VisualEntry> visuals = new ArrayList<>();
        Set<String> activeKeys = new LinkedHashSet<>();
        List<String> tooltips = new ArrayList<>();
        Set<String> seenTooltips = new LinkedHashSet<>();
        for (Instance instance : active) {
            total = total.plus(instance.effects);
            if (instance.definition != null) {
                activeKeys.add(instance.key);
                if (instance.visual != null && instance.visual.hasPatch())
                    visuals.add(new VisualEntry(instance.key, instance.visual));
                String line = instance.definition.tooltip();
                if (line.isEmpty()) {
                    var item = BuiltInRegistries.ITEM.get(instance.definition.item());
                    line = new ItemStack(item).getHoverName().getString();
                }
                if (!line.isBlank() && seenTooltips.add(line)) tooltips.add(line);
            }
        }
        VisualResolution visual = resolveVisual(profile.appearance(), visuals);
        return new Resolution(
                List.copyOf(active),
                total,
                visual.appearance,
                visual.signature,
                List.copyOf(tooltips),
                Set.copyOf(activeKeys));
    }

    private static final class Candidate {
        final Definition definition;
        int copies;

        Candidate(Definition definition, int copies) {
            this.definition = definition;
            this.copies = copies;
        }
    }

    record VisualEntry(String key, Visual visual) {}

    record VisualResolution(CustomDrillAppearance appearance, String signature) {}

    static VisualResolution resolveVisual(CustomDrillAppearance base, List<VisualEntry> patches) {
        if (patches.isEmpty()) {
            return new VisualResolution(base, base.visualSignature());
        }
        List<VisualEntry> ordered = new ArrayList<>(patches);
        ordered.sort(
                (a, b) -> {
                    int byPriority = Integer.compare(b.visual.priority(), a.visual.priority());
                    if (byPriority != 0) return byPriority;
                    return a.key.compareTo(b.key);
                });
        List<Visual> fields = ordered.stream().map(VisualEntry::visual).toList();
        ResourceLocation model = first(fields, Visual::model, base.model());
        ResourceLocation texture = first(fields, Visual::texture, base.texture());
        ResourceLocation workingTexture =
                first(fields, Visual::workingTexture, base.workingTexture());
        CustomDrillAppearance.RenderMode renderMode =
                first(fields, Visual::renderMode, base.renderMode());
        ResourceLocation animations = first(fields, Visual::animations, base.animations());
        String work = firstString(fields, Visual::workAnimation, base.workAnimationName());
        String idle = firstString(fields, Visual::idleAnimation, base.idleAnimationName());
        String startup = firstString(fields, Visual::startupAnimation, base.startupAnimationName());
        String stop = firstString(fields, Visual::stopAnimation, base.stopAnimationName());
        float animationSpeed = base.animationSpeed();
        for (Visual patch : fields) {
            if (patch.animationSpeed() != null) {
                animationSpeed = patch.animationSpeed();
                break;
            }
        }
        Map<String, BoneOverride> bones = new LinkedHashMap<>();
        for (Visual patch : fields) {
            for (BoneOverride bone : patch.bones()) bones.putIfAbsent(bone.bone(), bone);
        }
        List<BoneOverride> boneList = new ArrayList<>(bones.values());
        boneList.sort((a, b) -> a.bone().compareTo(b.bone()));
        CustomDrillAppearance resolved =
                base.withVisual(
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
                        boneList);
        return new VisualResolution(resolved, resolved.visualSignature());
    }

    private static <T> T first(
            List<Visual> patches, java.util.function.Function<Visual, T> getter, T fallback) {
        for (Visual patch : patches) {
            T value = getter.apply(patch);
            if (value != null) return value;
        }
        return fallback;
    }

    private static String firstString(
            List<Visual> patches,
            java.util.function.Function<Visual, String> getter,
            String fallback) {
        for (Visual patch : patches) {
            String value = getter.apply(patch);
            if (value != null) return value;
        }
        return fallback;
    }

    static void saveDirect(CompoundTag tag, Map<String, Integer> direct) {
        CompoundTag out = new CompoundTag();
        direct.forEach(
                (key, count) -> {
                    if (count != null && count > 0) out.putInt(key, count);
                });
        if (!out.isEmpty()) tag.put("DirectComponents", out);
    }

    static void loadDirect(CompoundTag tag, Map<String, Integer> direct) {
        direct.clear();
        if (!tag.contains("DirectComponents")) return;
        CompoundTag in = tag.getCompound("DirectComponents");
        for (String key : in.getAllKeys()) {
            if (key.length() > 32 || !key.matches("[a-z0-9_]{1,32}")) continue;
            int count = in.getInt(key);
            if (count > 0) direct.put(key, Math.min(count, 64));
        }
    }

    private static Set<String> stringSet(JsonObject o, String key, int limit) {
        Set<String> result = new LinkedHashSet<>();
        for (JsonElement element : array(o, key, limit)) {
            String value = primitiveString(element, key, 32);
            if (!result.add(value))
                throw new IllegalArgumentException("Duplicate entry in " + key + ": " + value);
        }
        return result;
    }

    private static float[] vector(JsonObject o, String key, float fallback, float min, float max) {
        if (!o.has(key)) return new float[] {fallback, fallback, fallback};
        JsonElement e = o.get(key);
        if (e instanceof JsonPrimitive p && p.isNumber()) {
            float value = finite(p, key, min, max);
            return new float[] {value, value, value};
        }
        if (!e.isJsonArray() || e.getAsJsonArray().size() != 3)
            throw new IllegalArgumentException(key + " must be a number or [x, y, z]");
        JsonArray array = e.getAsJsonArray();
        return new float[] {
            finite(array.get(0), key, min, max),
            finite(array.get(1), key, min, max),
            finite(array.get(2), key, min, max)
        };
    }

    private static float finite(JsonElement element, String key, float min, float max) {
        if (!(element instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException(key + " must contain numbers");
        double value = p.getAsDouble();
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(key + " outside " + min + ".." + max);
        return (float) value;
    }

    private static String optionalAnimationName(JsonObject o, String key) {
        if (!o.has(key)) return null;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isString())
            throw new IllegalArgumentException(key + " must be a string");
        String value = p.getAsString();
        if (value.length() > 80 || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid animation name");
        return value;
    }

    private static ResourceLocation optionalResource(JsonObject o, String key) {
        return o.has(key) ? resource(requireString(o, key, 160), key) : null;
    }

    private static ResourceLocation resource(String raw, String label) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null
                || raw.isEmpty()
                || id.getPath().length() > 160
                || id.getPath().contains(".."))
            throw new IllegalArgumentException("Invalid resource ID for " + label + ": " + raw);
        return id;
    }

    private static String requireString(JsonObject o, String key, int limit) {
        if (!o.has(key)) throw new IllegalArgumentException(key + " is required");
        return string(o, key, "", limit);
    }

    private static String string(JsonObject o, String key, String fallback, int limit) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isString())
            throw new IllegalArgumentException(key + " must be a string");
        String value = p.getAsString();
        if (value.length() > limit || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid " + key);
        return value;
    }

    private static int number(JsonObject o, String key, int fallback, int min, int max) {
        if (!o.has(key)) return fallback;
        JsonElement value = o.get(key);
        if (!(value instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException(key + " must be an integer");
        int result;
        try {
            result = p.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(key + " must be an integer");
        }
        if (result < min || result > max)
            throw new IllegalArgumentException(key + " outside " + min + ".." + max);
        return result;
    }

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isBoolean())
            throw new IllegalArgumentException(key + " must be a boolean");
        return p.getAsBoolean();
    }

    private static JsonObject object(JsonElement e, String label) {
        if (e == null || !e.isJsonObject())
            throw new IllegalArgumentException(label + " must be an object");
        return e.getAsJsonObject();
    }

    private static JsonArray array(JsonObject o, String key, int limit) {
        if (!o.has(key)) return new JsonArray();
        JsonElement e = o.get(key);
        if (!e.isJsonArray() || e.getAsJsonArray().size() > limit)
            throw new IllegalArgumentException(
                    key + " must be an array of at most " + limit + " entries");
        return e.getAsJsonArray();
    }

    private static void keys(JsonObject o, String... allowed) {
        Set<String> set = Set.of(allowed);
        if (!set.containsAll(o.keySet()))
            throw new IllegalArgumentException("Unknown option in " + o.keySet());
    }

    private static JsonPrimitive primitiveNumber(JsonElement element, String key) {
        if (!(element instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException(key + " must be a number");
        return p;
    }

    private static String primitiveString(JsonElement element, String key, int limit) {
        if (!(element instanceof JsonPrimitive p)
                || !p.isString()
                || p.getAsString().length() > limit)
            throw new IllegalArgumentException(key + " must be a short string");
        return p.getAsString();
    }

    /** Avoids direct GsonHelper dependency in the small helpers above. */
    private static final class GsonHelperCompat {
        static boolean hasObjectField(JsonObject root, String object, String field) {
            JsonElement value = root.get(object);
            if (value == null || !value.isJsonObject()) return false;
            JsonElement inner = value.getAsJsonObject().get(field);
            return inner != null;
        }
    }
}
