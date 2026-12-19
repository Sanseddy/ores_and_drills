package dev.client.worldcreation;

import dev.client.config.ConfigDiagnostics;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;

/**
 * Asks for one mod id for the priority list. Ids that are malformed or already listed can't be
 * confirmed; mods that aren't installed are allowed (packs may add them later) with a warning.
 * Installed ore mods that aren't listed yet are offered as one-click picks.
 */
final class ModIdInputScreen extends Screen {
    private static final String KEY = "gui.ores_and_drills.mod_priorities.";

    /** NeoForge mod id format. */
    private static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_]{1,63}");

    private static final int FIELD_WIDTH = 220;
    private static final int PICK_WIDTH = 106;
    private static final int MAX_PICK_ROWS = 6;

    private final Screen parent;
    private final String initial;
    private final Set<String> taken;
    private final List<String> suggestions;
    private final Consumer<String> onDone;
    private EditBox field;
    private Button done;
    private int visibleSuggestions;
    private Component status = Component.empty();
    private int statusColor;

    ModIdInputScreen(
            Screen parent,
            Component title,
            String initial,
            Set<String> taken,
            List<String> suggestions,
            Consumer<String> onDone) {
        super(title);
        this.parent = parent;
        this.initial = initial;
        this.taken = taken;
        this.suggestions = suggestions;
        this.onDone = onDone;
    }

    @Override
    protected void init() {
        int fieldWidth = Math.max(50, Math.min(FIELD_WIDTH, width - 16));
        int left = (width - fieldWidth) / 2;
        int top = fieldTop();
        String text = field == null ? initial : field.getValue();
        field =
                addRenderableWidget(
                        new EditBox(
                                this.font,
                                left,
                                top,
                                fieldWidth,
                                20,
                                Component.translatable(KEY + "mod_id")));
        field.setMaxLength(64);
        field.setValue(text);
        field.setResponder(value -> validate());
        setInitialFocus(field);

        // Quick picks: two columns under the field, capped so the dialog never runs off screen.
        int rows = Math.max(0, Math.min(MAX_PICK_ROWS, (this.height - 36 - (top + 44)) / 22));
        visibleSuggestions = Math.min(suggestions.size(), rows * 2);
        int pickWidth = Math.max(24, Math.min(PICK_WIDTH, (fieldWidth - 4) / 2));
        for (int index = 0; index < visibleSuggestions; index++) {
            String mod = suggestions.get(index);
            int x = this.width / 2 - pickWidth - 2 + (index % 2) * (pickWidth + 4);
            int y = top + 44 + (index / 2) * 22;
            Component name = ModPrioritiesScreen.modName(mod);
            String label = ConfigDiagnostics.clip(this.font, name, pickWidth - 8);
            addRenderableWidget(
                    Button.builder(Component.literal(label), button -> field.setValue(mod))
                            .bounds(x, y, pickWidth, 20)
                            .tooltip(Tooltip.create(name.copy().append(" (" + mod + ")")))
                            .build());
        }

        int buttonY = this.height - 28;
        done =
                addRenderableWidget(
                        Button.builder(
                                        Component.translatable(
                                                "gui.ores_and_drills.ore_settings.done"),
                                        button -> {
                                            onDone.accept(field.getValue().trim());
                                            this.minecraft.setScreen(parent);
                                        })
                                .bounds(ConfigDiagnostics.footerX(width, 2, 0), buttonY, ConfigDiagnostics.footerWidth(width, 2), 20)
                                .build());
        addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.ores_and_drills.ore_settings.cancel"),
                                button -> onClose())
                        .bounds(ConfigDiagnostics.footerX(width, 2, 1), buttonY, ConfigDiagnostics.footerWidth(width, 2), 20)
                        .build());
        validate();
        addRenderableOnly(ConfigDiagnostics.hint(width, this::diagnosticRows));
    }

    private int fieldTop() {
        return Math.max(32, this.height / 2 - 70);
    }

    private List<Component> diagnosticRows() {
        String mod = field.getValue().trim();
        boolean syntax = MOD_ID.matcher(mod).matches();
        boolean duplicate = syntax && taken.contains(mod);
        boolean installed = syntax && ModList.get().isLoaded(mod);
        Component state = mod.isEmpty() ? ConfigDiagnostics.label("id_empty", "Enter a mod ID")
                : !syntax ? Component.translatable(KEY + "invalid")
                : duplicate ? Component.translatable(KEY + "duplicate")
                : installed ? ConfigDiagnostics.label("id_installed", "The mod is installed")
                : Component.translatable(KEY + "not_installed_warning");
        return List.of(
                state,
                ConfigDiagnostics.label("id_counts", "Taken: %s · quick picks: %s/%s",
                        taken.size(), visibleSuggestions, suggestions.size()),
                syntax && !duplicate ? ConfigDiagnostics.label("ready", "Ready to save")
                        : ConfigDiagnostics.label("blocked", "Save unavailable: fix invalid fields"));
    }

    private void validate() {
        String mod = field.getValue().trim();
        boolean valid = MOD_ID.matcher(mod).matches() && !taken.contains(mod);
        if (mod.isEmpty()) {
            status = Component.empty();
        } else if (!MOD_ID.matcher(mod).matches()) {
            status = Component.translatable(KEY + "invalid");
            statusColor = 0xFF5555;
        } else if (taken.contains(mod)) {
            status = Component.translatable(KEY + "duplicate");
            statusColor = 0xFF5555;
        } else if (!ModList.get().isLoaded(mod)) {
            status = Component.translatable(KEY + "not_installed_warning");
            statusColor = 0xFFD080;
        } else {
            status = ModPrioritiesScreen.modName(mod);
            statusColor = 0x80FF80;
        }
        field.setTextColor(mod.isEmpty() || valid ? 0xE0E0E0 : 0xFF5555);
        if (done != null) done.active = valid;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Enter confirms like "Done" when the id is acceptable.
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && done != null && done.active) {
            done.onPress();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        int top = fieldTop();
        ConfigDiagnostics.title(guiGraphics, this.font, this.title, this.width, top - 16);
        ConfigDiagnostics.centered(guiGraphics, this.font, status, this.width, 8, top + 26, statusColor);
        if (visibleSuggestions > 0) {
            ConfigDiagnostics.centered(guiGraphics, this.font, Component.translatable(KEY + "suggestions"),
                    this.width, 8, top + 36 - this.font.lineHeight / 2, 0xA0A0A0);
        }
    }
}
