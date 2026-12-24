package icey.laneassist;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Mod Menu settings screen for lane assist, built from vanilla widgets so it
 * has no dependency beyond Mod Menu itself (which loads this class only when
 * installed).
 *
 * <p>Edits happen on a draft copy of the config. Done applies and saves it;
 * Cancel or Esc leaves the live config untouched. Changes take effect on the
 * next client tick.</p>
 */
public final class IceysHorseLaneAssistConfigScreen extends Screen {

    private static final String PREFIX = "config.iceys-horse-lane-assist.";
    private static final int WHITE = 0xFFFFFF;
    private static final int GREY = 0xA0A0A0;

    private enum Category {
        OVERVIEW,
        INTERSECTIONS,
        LANE_KEEPING,
        GEARS,
        FEEDBACK;

        private String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private record LabelRow(int x, int y, int width, String labelKey, String tooltipKey) {}

    @FunctionalInterface
    private interface ControlFactory {
        AbstractWidget create(int x, int y, int width, int height);
    }

    private record OptionRow(String labelKey, String tooltipKey, ControlFactory factory) {}

    private final Screen parent;
    private LaneAssistConfig.Data draft;
    private Category category = Category.OVERVIEW;
    private final List<LabelRow> labels = new ArrayList<>();

    private int contentLeft;
    private int contentRight;
    private int labelWidth;
    private int controlWidth;

    public IceysHorseLaneAssistConfigScreen(Screen parent) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.draft = LaneAssistConfig.copyOf(LaneAssistConfig.get());
    }

    @Override
    protected void init() {
        labels.clear();
        int contentWidth = Math.min(440, Math.max(120, width - 24));
        contentLeft = (width - contentWidth) / 2;
        contentRight = contentLeft + contentWidth;
        controlWidth = Math.min(160, Math.max(100, contentWidth / 5 * 2));
        labelWidth = contentWidth - controlWidth - 10;

        // Category tabs.
        Category[] categories = Category.values();
        int tabGap = 4;
        int tabWidth = (contentWidth - tabGap * (categories.length - 1)) / categories.length;
        int tabX = contentLeft;
        for (Category option : categories) {
            boolean active = option == category;
            Component text = Component.translatable(PREFIX + "category." + option.key());
            if (active) {
                text = text.copy().withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE);
            }
            Category target = option;
            addRenderableWidget(Button.builder(text, button -> minecraft.execute(() -> {
                if (category != target) {
                    category = target;
                    rebuildWidgets();
                }
            })).bounds(tabX, 34, tabWidth, 20).build());
            tabX += tabWidth + tabGap;
        }

        // Option rows: label on the left, control on the right.
        List<OptionRow> rows = rowsFor(category);
        int footerY = height - 26;
        int top = 58;
        int available = Math.max(60, footerY - 6 - top);
        int rowHeight = Math.max(18, Math.min(24, available / Math.max(1, rows.size())));
        int controlHeight = Math.min(20, rowHeight);
        int y = top;
        for (OptionRow row : rows) {
            labels.add(new LabelRow(contentLeft, y, labelWidth, row.labelKey(), row.tooltipKey()));
            AbstractWidget control = row.factory().create(contentRight - controlWidth,
                    y + (rowHeight - controlHeight) / 2, controlWidth, controlHeight);
            control.setTooltip(Tooltip.create(Component.translatable(row.tooltipKey())));
            addRenderableWidget(control);
            y += rowHeight;
        }

        // Footer: Reset Defaults | Cancel | Done.
        int gap = 4;
        int doneWidth = Math.max(60, (contentWidth - gap * 2) / 4);
        int cancelWidth = doneWidth;
        int resetWidth = contentWidth - doneWidth - cancelWidth - gap * 2;
        int footerX = contentLeft;
        Button reset = Button.builder(Component.translatable(PREFIX + "reset"), button -> minecraft.execute(() -> {
            draft = new LaneAssistConfig.Data();
            rebuildWidgets();
        })).bounds(footerX, footerY, resetWidth, 20).build();
        reset.setTooltip(Tooltip.create(Component.translatable(PREFIX + "reset.tooltip")));
        addRenderableWidget(reset);
        footerX += resetWidth + gap;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(footerX, footerY, cancelWidth, 20).build());
        footerX += cancelWidth + gap;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            LaneAssistConfig.apply(draft);
            minecraft.gui.setScreen(parent);
        }).bounds(footerX, footerY, doneWidth, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(extractor, mouseX, mouseY, partialTick);
        extractor.centeredText(font, title, width / 2, 10, WHITE);
        extractor.centeredText(font,
                Component.translatable(PREFIX + "category." + category.key() + ".desc"),
                width / 2, 21, GREY);
        for (LabelRow row : labels) {
            extractor.text(font, Component.translatable(row.labelKey()), row.x(), row.y() + 6, WHITE);
            if (mouseX >= row.x() && mouseX < row.x() + row.width()
                    && mouseY >= row.y() && mouseY < row.y() + 18) {
                extractor.setTooltipForNextFrame(font,
                        Tooltip.splitTooltip(minecraft, Component.translatable(row.tooltipKey())),
                        mouseX, mouseY);
            }
        }
    }

    /** Esc, Cancel and the parent screen's back button all discard the draft. */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private List<OptionRow> rowsFor(Category selected) {
        return switch (selected) {
            case OVERVIEW -> List.of(
                    toggle("dangerousMode", draft.dangerousMode, value -> draft.dangerousMode = value),
                    toggle("intersectionsEnabled", draft.intersectionsEnabled,
                            value -> draft.intersectionsEnabled = value),
                    toggle("requireCruise", draft.requireCruise, value -> draft.requireCruise = value));
            case INTERSECTIONS -> List.of(
                    intSlider("intersectionApproachBlocks", 2, 32, 1, "unit.blocks",
                            draft.intersectionApproachBlocks, value -> draft.intersectionApproachBlocks = value),
                    intSlider("intersectionScanBlocks", 16, 128, 4, "unit.blocks",
                            draft.intersectionScanBlocks, value -> draft.intersectionScanBlocks = value),
                    intSlider("intersectionScanCells", 256, 8192, 128, "unit.cells",
                            draft.intersectionScanCells, value -> draft.intersectionScanCells = value),
                    doubleSlider("intersectionDecisionMargin", 0.0D, 20.0D, 0.5D, 1, "unit.blocks",
                            draft.intersectionDecisionMargin, value -> draft.intersectionDecisionMargin = value),
                    intSlider("intersectionMinArmBlocks", 1, 8, 1, "unit.blocks",
                            draft.intersectionMinArmBlocks, value -> draft.intersectionMinArmBlocks = value),
                    doubleSlider("intersectionClearBlocks", 2.0D, 12.0D, 0.5D, 1, "unit.blocks",
                            draft.intersectionClearBlocks, value -> draft.intersectionClearBlocks = value),
                    intSlider("manualPathMinBlocks", 2, 10, 1, "unit.blocks",
                            draft.manualPathMinBlocks, value -> draft.manualPathMinBlocks = value));
            case LANE_KEEPING -> List.of(
                    intSlider("lookaheadBlocks", 2, 10, 1, "unit.blocks",
                            draft.lookaheadBlocks, value -> draft.lookaheadBlocks = value),
                    intSlider("scanLengthBlocks", 6, 24, 1, "unit.blocks",
                            draft.scanLengthBlocks, value -> draft.scanLengthBlocks = value),
                    intSlider("pathGraceTicks", 0, 60, 1, "unit.ticks",
                            draft.pathGraceTicks, value -> draft.pathGraceTicks = value),
                    intSlider("gapBridgeBlocks", 0, 4, 1, "unit.blocks",
                            draft.gapBridgeBlocks, value -> draft.gapBridgeBlocks = value),
                    intSlider("rampBudgetBlocks", 0, 8, 1, "unit.blocks",
                            draft.rampBudgetBlocks, value -> draft.rampBudgetBlocks = value),
                    doubleSlider("maxStepUp", 0.5D, 2.0D, 0.25D, 2, "unit.blocks",
                            draft.maxStepUp, value -> draft.maxStepUp = value),
                    doubleSlider("maxStepDown", 0.5D, 3.0D, 0.25D, 2, "unit.blocks",
                            draft.maxStepDown, value -> draft.maxStepDown = value),
                    intSlider("stuckReleaseTicks", 10, 120, 5, "unit.ticks",
                            draft.stuckReleaseTicks, value -> draft.stuckReleaseTicks = value));
            case GEARS -> List.of(
                    toggle("cornerGearDown", draft.cornerGearDown, value -> draft.cornerGearDown = value),
                    doubleSlider("cornerGearDownAngle", 5.0D, 45.0D, 1.0D, 0, "unit.degrees",
                            draft.cornerGearDownAngle, value -> draft.cornerGearDownAngle = value),
                    doubleSlider("cornerStraightenAngle", 2.0D, 30.0D, 1.0D, 0, "unit.degrees",
                            draft.cornerStraightenAngle, value -> draft.cornerStraightenAngle = value),
                    intSlider("cornerRestoreTicks", 5, 100, 5, "unit.ticks",
                            draft.cornerRestoreTicks, value -> draft.cornerRestoreTicks = value),
                    intSlider("cornerShiftCooldownTicks", 0, 40, 1, "unit.ticks",
                            draft.cornerShiftCooldownTicks, value -> draft.cornerShiftCooldownTicks = value));
            case FEEDBACK -> List.of(
                    toggle("showMessages", draft.showMessages, value -> draft.showMessages = value),
                    toggle("debugLog", draft.debugLog, value -> draft.debugLog = value),
                    toggle("debugParticles", draft.debugParticles, value -> draft.debugParticles = value));
        };
    }

    private OptionRow toggle(String name, boolean initial, Consumer<Boolean> setter) {
        return new OptionRow(optionLabel(name), optionTooltip(name), (x, y, width, height) ->
                CycleButton.onOffBuilder(initial).create(x, y, width, height,
                        Component.translatable(optionLabel(name)),
                        (button, value) -> setter.accept(value)));
    }

    private OptionRow intSlider(String name, int min, int max, int step, String unit,
                                int initial, Consumer<Integer> setter) {
        return new OptionRow(optionLabel(name), optionTooltip(name), (x, y, width, height) ->
                new OptionSlider(x, y, width, height, min, max, step, 0, unit, initial,
                        value -> setter.accept((int) Math.round(value))));
    }

    private OptionRow doubleSlider(String name, double min, double max, double step, int decimals,
                                   String unit, double initial, Consumer<Double> setter) {
        return new OptionRow(optionLabel(name), optionTooltip(name), (x, y, width, height) ->
                new OptionSlider(x, y, width, height, min, max, step, decimals, unit, initial, setter));
    }

    private static String optionLabel(String name) {
        return PREFIX + "option." + name;
    }

    private static String optionTooltip(String name) {
        return PREFIX + "option." + name + ".tooltip";
    }

    /** Slider that snaps to a step and writes its value straight into the draft config. */
    private static final class OptionSlider extends AbstractSliderButton {
        private final double min;
        private final double max;
        private final double step;
        private final int decimals;
        private final String unitKey;
        private final Consumer<Double> setter;

        private OptionSlider(int x, int y, int width, int height, double min, double max, double step,
                             int decimals, String unitKey, double initial, Consumer<Double> setter) {
            super(x, y, width, height, Component.empty(), (Mth.clamp(initial, min, max) - min) / (max - min));
            this.min = min;
            this.max = max;
            this.step = Math.max(1.0E-6D, step);
            this.decimals = Math.max(0, decimals);
            this.unitKey = unitKey;
            this.setter = setter;
            updateMessage();
        }

        private double snapped() {
            double raw = min + value * (max - min);
            double snapped = min + Math.round((raw - min) / step) * step;
            return Mth.clamp(snapped, min, max);
        }

        @Override
        protected void updateMessage() {
            double current = snapped();
            String number = decimals == 0
                    ? Long.toString(Math.round(current))
                    : String.format(Locale.ROOT, "%." + decimals + "f", current);
            setMessage(Component.translatable(PREFIX + unitKey, number));
        }

        @Override
        protected void applyValue() {
            setter.accept(snapped());
        }
    }
}
