package dev.compat.jei;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.drill.custom.CustomDrillViewerCatalog.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Every template has the five original recipe anchors; authors may reposition but cannot omit them.
 */
record CustomDrillJeiLayout(
        Point ore,
        Point result,
        Point fluid,
        Point drill,
        Point notes,
        List<Label> labels,
        @Nullable ResourceLocation background,
        int textColor,
        @Nullable ResourceLocation category,
        String categoryTitle) {
    static final int WIDTH = 176;
    static final int HEIGHT = 156;
    static final int FLUID_W = 14;
    static final int FLUID_H = 54;
    static final int NOTES_W = 170;
    static final int NOTES_H = 44;
    private static final Point ORE = new Point(105, 8);
    private static final Point RESULT = new Point(145, 8);
    private static final Point FLUID = new Point(70, 8);
    private static final Point DRILL = new Point(8, 8);
    private static final Point NOTES = new Point(3, 104);
    private static final Set<String> ANCHORS = Set.of("ore", "result", "fluid", "drill", "notes");

    record Point(int x, int y) {}

    record Label(String text, Point at, int width) {}

    private record Area(Point at, int w, int h) {
        boolean inside() {
            return w > 0
                    && h > 0
                    && at.x >= 0
                    && at.y >= 0
                    && at.x <= WIDTH - w
                    && at.y <= HEIGHT - h;
        }

        boolean overlaps(Area other) {
            return at.x < other.at.x + other.w
                    && at.x + w > other.at.x
                    && at.y < other.at.y + other.h
                    && at.y + h > other.at.y;
        }
    }

    static CustomDrillJeiLayout read(Entry entry) {
        JsonObject declaration = entry.jei();
        ResourceLocation category = null;
        String title = "";
        if (declaration.has("category")) {
            try {
                JsonObject requested = declaration.getAsJsonObject("category");
                ResourceLocation id =
                        ResourceLocation.tryParse(requiredString(requested, "id", 100));
                title = requiredString(requested, "title", 80);
                // Scope the actual JEI recipe UID beneath the mod's own namespace so an author's
                // requested ID cannot replace vanilla or another plugin's recipe type.
                if (id == null) throw new IllegalArgumentException("Invalid category id");
                category =
                        ResourceLocation.fromNamespaceAndPath(
                                "ores_and_drills",
                                "custom_drills/" + id.getNamespace() + "/" + id.getPath());
            } catch (RuntimeException e) {
                dev.OresAndDrillsMod.LOGGER.warn(
                        "Custom drill {} ignores invalid JEI category: {}",
                        entry.id(),
                        e.getMessage());
            }
        }
        try {
            ResourceLocation background = null;
            if (declaration.has("background")) {
                background =
                        ResourceLocation.tryParse(requiredString(declaration, "background", 180));
                if (background == null
                        || !background.getPath().startsWith("textures/")
                        || !background.getPath().endsWith(".png")) {
                    throw new IllegalArgumentException(
                            "JEI background must be a resource under textures/*.png");
                }
            }
            int color = 0x404040;
            if (declaration.has("text_color")) {
                String hex = requiredString(declaration, "text_color", 7);
                if (!hex.matches("#[0-9a-fA-F]{6}"))
                    throw new IllegalArgumentException("JEI text_color must be #RRGGBB");
                color = Integer.parseInt(hex.substring(1), 16);
            }
            JsonObject layout =
                    declaration.has("layout")
                            ? declaration.getAsJsonObject("layout")
                            : new JsonObject();
            if (!ANCHORS.containsAll(layout.keySet()))
                throw new IllegalArgumentException("Unknown JEI layout anchor");
            Point ore = point(layout, "ore", ORE);
            Point result = point(layout, "result", RESULT);
            Point fluid = point(layout, "fluid", FLUID);
            Point drill = point(layout, "drill", DRILL);
            Point notes = point(layout, "notes", NOTES);
            List<Area> areas =
                    new ArrayList<>(
                            List.of(
                                    new Area(ore, 16, 16),
                                    new Area(result, 16, 16),
                                    new Area(fluid, FLUID_W, FLUID_H),
                                    new Area(drill, 16, 16),
                                    new Area(notes, NOTES_W, NOTES_H)));
            List<Label> labels = new ArrayList<>();
            if (declaration.has("labels")) {
                var decorations = declaration.getAsJsonArray("labels");
                if (decorations.size() > 6)
                    throw new IllegalArgumentException("At most six JEI labels");
                for (JsonElement element : decorations) {
                    var item = element.getAsJsonObject();
                    Point at = new Point(integer(item.get("x")), integer(item.get("y")));
                    int width = integer(item.get("width"));
                    if (width < 8) throw new IllegalArgumentException("Invalid label width");
                    labels.add(new Label(requiredString(item, "text", 60), at, width));
                    areas.add(new Area(at, width, 10));
                }
            }
            validate(areas);
            return new CustomDrillJeiLayout(
                    ore,
                    result,
                    fluid,
                    drill,
                    notes,
                    List.copyOf(labels),
                    background,
                    color,
                    category,
                    title);
        } catch (RuntimeException e) {
            dev.OresAndDrillsMod.LOGGER.warn(
                    "Custom drill {} uses the default JEI layout: {}", entry.id(), e.getMessage());
            return new CustomDrillJeiLayout(
                    ORE, RESULT, FLUID, DRILL, NOTES, List.of(), null, 0x404040, category, title);
        }
    }

    boolean hasNotes(double x, double y) {
        return x >= notes.x && x < notes.x + NOTES_W && y >= notes.y && y < notes.y + NOTES_H;
    }

    private static void validate(List<Area> areas) {
        var checked = new ArrayList<Area>();
        for (Area area : areas) {
            if (!area.inside() || checked.stream().anyMatch(area::overlaps))
                throw new IllegalArgumentException(
                        "Required JEI slots must be in bounds and must not overlap");
            checked.add(area);
        }
    }

    private static Point point(JsonObject layout, String key, Point defaultValue) {
        if (!layout.has(key)) return defaultValue; // This anchor is still rendered.
        var list = layout.getAsJsonArray(key);
        if (list.size() != 2) throw new IllegalArgumentException(key + " must be [x, y]");
        return new Point(integer(list.get(0)), integer(list.get(1)));
    }

    private static int integer(JsonElement element) {
        if (!(element instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException("JEI layout coordinates must be integers");
        return p.getAsBigDecimal().intValueExact();
    }

    private static String requiredString(JsonObject o, String key, int maxLength) {
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isString())
            throw new IllegalArgumentException("Expected a JEI " + key + " string");
        String s = p.getAsString();
        if (s.isBlank() || s.length() > maxLength || s.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid JEI " + key);
        return s;
    }
}
