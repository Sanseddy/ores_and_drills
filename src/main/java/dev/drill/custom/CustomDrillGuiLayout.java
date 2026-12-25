package dev.drill.custom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** Data-only KubeJS layout. Never evaluate scripts received from a server on the client. */
public record CustomDrillGuiLayout(
        int width,
        int height,
        ResourceLocation background,
        int textureWidth,
        int textureHeight,
        int inventoryX,
        int inventoryY,
        String title,
        Map<String, String> statusText,
        List<SlotSpec> slots,
        List<Widget> widgets) {
    public static final int MAX_BYTES = 16_384;
    public static final int MAX_VISIBLE_TANKS = 8;
    public static final int MAX_MODULES = 6;
    public static final int MAX_HEADS = 6;
    public static final int MAX_PREVIEWS = 12;
    public static final int MAX_OUTPUTS = 128;

    public enum SlotKind {
        OUTPUT,
        PREVIEW,
        MODULE,
        HEAD
    }

    public record SlotSpec(SlotKind kind, int index, int x, int y) {}

    public enum WidgetKind {
        LABEL,
        BAR,
        TANK
    }

    public record Widget(
            WidgetKind kind,
            String binding,
            String text,
            String tooltip,
            int x,
            int y,
            int width,
            int height,
            int color,
            String direction,
            ResourceLocation texture,
            int u,
            int v,
            int textureWidth,
            int textureHeight) {}

    private record Box(int x, int y, int w, int h) {
        boolean overlaps(Box b) {
            return x < b.x + b.w && b.x < x + w && y < b.y + b.h && b.y < y + h;
        }
    }

    public static CustomDrillGuiLayout parse(
            JsonObject root, List<String> tanks, int modules, int outputs) {
        return parse(root, tanks, modules, 0, outputs);
    }

    public static CustomDrillGuiLayout parse(
            JsonObject root, List<String> tanks, int modules, int heads, int outputs) {
        if (root.size() == 0) return defaults(tanks, modules, heads, outputs);
        requireKeys(
                root,
                "gui",
                "width",
                "height",
                "background",
                "texture_width",
                "texture_height",
                "inventory_x",
                "inventory_y",
                "title",
                "status_text",
                "slots",
                "widgets");
        int w = integer(root, "width", 176, 176, 320);
        int h = integer(root, "height", 194, 110, 320);
        int ix = integer(root, "inventory_x", 8, 1, w - 161);
        int iy = integer(root, "inventory_y", h - 81, 11, h - 75);
        int tw = integer(root, "texture_width", 256, w, 1024);
        int th = integer(root, "texture_height", 256, Math.min(256, h), 1024);
        ResourceLocation background = texture(root, "background");
        if (background != null && th < h)
            throw new IllegalArgumentException("GUI canvas exceeds background texture");
        var slots = new ArrayList<SlotSpec>();
        var widgets = new ArrayList<Widget>();
        var occupied = new ArrayList<Box>();
        occupied.add(new Box(ix - 1, iy - 1, 162, 54));
        occupied.add(new Box(ix - 1, iy + 57, 162, 18));
        Set<String> seen = new HashSet<>();
        JsonArray inputSlots = array(root, "slots");
        if (inputSlots.size() > MAX_OUTPUTS + MAX_MODULES + MAX_HEADS + MAX_PREVIEWS)
            throw new IllegalArgumentException("Too many GUI slots");
        for (JsonElement elem : inputSlots) {
            JsonObject row = elem.getAsJsonObject();
            requireKeys(row, "slot", "kind", "index", "x", "y");
            SlotKind kind =
                    SlotKind.valueOf(
                            string(row, "kind", "", 16).toUpperCase(java.util.Locale.ROOT));
            int max =
                    switch (kind) {
                        case OUTPUT -> outputs;
                        case PREVIEW -> MAX_PREVIEWS;
                        case MODULE -> modules;
                        case HEAD -> heads;
                    };
            int index = integer(row, "index", 0, 0, max - 1);
            int x = integer(row, "x", -1, 1, w - 17);
            int y = integer(row, "y", -1, 1, h - 17);
            Box box = new Box(x - 1, y - 1, 18, 18);
            if (!seen.add(kind + ":" + index) || occupied.stream().anyMatch(box::overlaps))
                throw new IllegalArgumentException(
                        "Duplicate or overlapping GUI slot at " + x + "," + y);
            occupied.add(box);
            slots.add(new SlotSpec(kind, index, x, y));
        }
        JsonArray inputWidgets = array(root, "widgets");
        if (inputWidgets.size() > 32) throw new IllegalArgumentException("Too many GUI widgets");
        for (JsonElement elem : inputWidgets) {
            JsonObject row = elem.getAsJsonObject();
            requireKeys(
                    row,
                    "widget",
                    "kind",
                    "binding",
                    "text",
                    "tooltip",
                    "x",
                    "y",
                    "width",
                    "height",
                    "color",
                    "direction",
                    "texture",
                    "u",
                    "v",
                    "texture_width",
                    "texture_height");
            WidgetKind kind =
                    WidgetKind.valueOf(
                            string(row, "kind", "label", 16).toUpperCase(java.util.Locale.ROOT));
            String binding = string(row, "binding", "", 56);
            if (kind == WidgetKind.TANK && !binding.startsWith("tank:"))
                binding = "tank:" + binding;
            if (binding.startsWith("tank:") && !tanks.contains(binding.substring(5)))
                throw new IllegalArgumentException("GUI references an unknown tank: " + binding);
            if (!binding.startsWith("tank:")
                    && !Set.of("", "energy", "progress", "productivity", "status")
                            .contains(binding))
                throw new IllegalArgumentException("Unknown GUI binding " + binding);
            if (kind == WidgetKind.BAR && (binding.isEmpty() || binding.equals("status")))
                throw new IllegalArgumentException("Bar requires numeric telemetry");
            if (kind == WidgetKind.TANK && !binding.startsWith("tank:"))
                throw new IllegalArgumentException("Tank widget requires a named tank");
            int x = integer(row, "x", 8, 0, w - 1), y = integer(row, "y", 8, 0, h - 1);
            int ww = integer(row, "width", Math.min(80, w - x), 1, w - x);
            int wh = integer(row, "height", Math.min(10, h - y), 1, h - y);
            int color =
                    integer(
                            row,
                            "color",
                            kind == WidgetKind.LABEL ? 0x404040 : 0x6485ad,
                            0,
                            0xffffff);
            String direction =
                    string(row, "direction", kind == WidgetKind.TANK ? "up" : "right", 8);
            if (!Set.of("right", "left", "up", "down").contains(direction))
                throw new IllegalArgumentException("Invalid GUI fill direction");
            ResourceLocation sprite = texture(row, "texture");
            int u = integer(row, "u", 0, 0, 1023), v = integer(row, "v", 0, 0, 1023);
            int sw = integer(row, "texture_width", 256, 1, 1024),
                    sh = integer(row, "texture_height", 256, 1, 1024);
            if (sprite != null && (u + ww > sw || v + wh > sh))
                throw new IllegalArgumentException("Widget exceeds sprite source size");
            widgets.add(
                    new Widget(
                            kind,
                            binding,
                            string(row, "text", "", 128),
                            string(row, "tooltip", "", 160),
                            x,
                            y,
                            ww,
                            wh,
                            color,
                            direction,
                            sprite,
                            u,
                            v,
                            sw,
                            sh));
        }
        if (slots.stream().noneMatch(s -> s.kind == SlotKind.OUTPUT))
            throw new IllegalArgumentException(
                    "Add at least one extract-only output slot to gui.slots");
        if (slots.stream().filter(s -> s.kind == SlotKind.MODULE).count() != modules)
            throw new IllegalArgumentException("An enabled module slot cannot be hidden");
        if (slots.stream().filter(s -> s.kind == SlotKind.HEAD).count() != heads)
            throw new IllegalArgumentException("An enabled head slot cannot be hidden");
        Map<String, String> statuses = new LinkedHashMap<>();
        if (root.has("status_text")) {
            JsonObject configured = root.getAsJsonObject("status_text");
            for (String key : configured.keySet()) {
                if (!CustomDrillDebugMenu.isKnownState(key))
                    throw new IllegalArgumentException("Unknown GUI status " + key);
                statuses.put(key, string(configured, key, "", 128));
            }
        }
        return new CustomDrillGuiLayout(
                w,
                h,
                background,
                tw,
                th,
                ix,
                iy,
                string(root, "title", "", 80),
                Map.copyOf(statuses),
                List.copyOf(slots),
                List.copyOf(widgets));
    }

    public static CustomDrillGuiLayout defaults(List<String> tanks, int modules, int outputs) {
        return defaults(tanks, modules, 0, outputs);
    }

    public static CustomDrillGuiLayout defaults(
            List<String> tanks, int modules, int heads, int outputs) {
        var slots = new ArrayList<SlotSpec>();
        var widgets = new ArrayList<Widget>();
        for (int i = 0; i < (outputs > 9 ? 1 : outputs); i++)
            slots.add(new SlotSpec(SlotKind.OUTPUT, i, 8 + 18 * i, 42));
        int componentSlots = heads + modules;
        for (int i = 0; i < componentSlots; i++) {
            SlotKind kind = i < heads ? SlotKind.HEAD : SlotKind.MODULE;
            int index = kind == SlotKind.HEAD ? i : i - heads;
            slots.add(new SlotSpec(kind, index, 8 + 18 * (i % 8), 68 + 18 * (i / 8)));
        }
        widgets.add(
                new Widget(
                        WidgetKind.LABEL,
                        "status",
                        "{status}",
                        "",
                        8,
                        19,
                        162,
                        9,
                        0x404040,
                        "right",
                        null,
                        0,
                        0,
                        256,
                        256));
        widgets.add(
                new Widget(
                        WidgetKind.BAR,
                        "progress",
                        "",
                        "{value}/{max}",
                        8,
                        31,
                        162,
                        6,
                        0x4daa52,
                        "right",
                        null,
                        0,
                        0,
                        256,
                        256));
        widgets.add(
                new Widget(
                        WidgetKind.BAR,
                        "energy",
                        "",
                        "{value}/{max} FE",
                        8,
                        88,
                        162,
                        5,
                        0xa7434d,
                        "right",
                        null,
                        0,
                        0,
                        256,
                        256));
        for (int i = 0; i < tanks.size(); i++) {
            int x = 8 + (i % 4) * 41, y = 99 + (i / 4) * 24;
            String name = tanks.get(i);
            widgets.add(
                    new Widget(
                            WidgetKind.LABEL,
                            "tank:" + name,
                            name,
                            "",
                            x,
                            y,
                            40,
                            9,
                            0x404040,
                            "right",
                            null,
                            0,
                            0,
                            256,
                            256));
            widgets.add(
                    new Widget(
                            WidgetKind.TANK,
                            "tank:" + name,
                            "",
                            "{fluid}: {value}/{max} mB",
                            x,
                            y + 10,
                            34,
                            8,
                            0x4d83be,
                            "right",
                            null,
                            0,
                            0,
                            256,
                            256));
        }
        return new CustomDrillGuiLayout(
                176,
                231,
                null,
                256,
                256,
                8,
                150,
                "",
                Map.of(),
                List.copyOf(slots),
                List.copyOf(widgets));
    }

    private static void requireKeys(JsonObject o, String where, String... keys) {
        if (!Set.of(keys).containsAll(o.keySet()))
            throw new IllegalArgumentException("Unknown " + where + " field");
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static int integer(JsonObject o, String key, int fallback, int min, int max) {
        if (o.has(key) && (!(o.get(key) instanceof JsonPrimitive p) || !p.isNumber()))
            throw new IllegalArgumentException("GUI " + key + " must be an integer");
        int value = o.has(key) ? o.get(key).getAsBigDecimal().intValueExact() : fallback;
        if (value < min || value > max)
            throw new IllegalArgumentException("Invalid GUI " + key + ": " + value);
        return value;
    }

    private static String string(JsonObject o, String key, String fallback, int max) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isString())
            throw new IllegalArgumentException("GUI " + key + " must be text");
        String text = p.getAsString();
        if (text.length() > max || text.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid GUI " + key);
        return text;
    }

    private static ResourceLocation texture(JsonObject o, String key) {
        String value = string(o, key, "", 160);
        if (value.isEmpty()) return null;
        var id = ResourceLocation.tryParse(value);
        if (id == null || !id.getPath().startsWith("textures/") || !id.getPath().endsWith(".png"))
            throw new IllegalArgumentException("GUI " + key + " must name a texture PNG resource");
        return id;
    }
}
