package icey.laneassist;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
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
 * <p>Every option has a visible title above its control (or beside it on very
 * short windows), so nothing needs hovering to understand. A search box filters
 * all settings, and each category can be reset on its own. Edits happen on a
 * draft copy of the config: Done applies and saves it, Cancel or Esc leaves the
 * live config untouched.</p>
 */
public final class IceysHorseLaneAssistConfigScreen extends Screen {

    private static final String PREFIX = "config.iceys-horse-lane-assist.";
    // GuiGraphicsExtractor text colours are ARGB - the alpha byte matters.
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFB0B0B0;
    private static final int GREEN = 0xFF9BE89B;
    private static final int GOLD = 0xFFFFD866;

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

    private record LabelRow(int x, int y, int width, int textY, String labelKey, Category category,
                            String tooltipKey) {}

    @FunctionalInterface
    private interface ControlFactory {
        AbstractWidget create(int x, int y, int width, int height);
    }

    private record OptionRow(Category category, String labelKey, String tooltipKey, ControlFactory factory) {}

    private record ActionButton(Component label, String tooltipKey, Runnable action) {}

    private final Screen parent;
    private LaneAssistConfig.Data draft;
    private Category category = Category.OVERVIEW;
    private final List<LabelRow> labels = new ArrayList<>();

    // Search / paging state is kept across widget rebuilds.
    private String searchText = "";
    private String searchQuery = "";
    private EditBox searchBox;
    private boolean focusSearch;
    private int searchCursor;
    private int scrollOffset;
    private int visibleRowCount;
    private int matchedRowCount;
    private Component statusMessage;
    private int statusX;
    private int statusY;

    private int contentLeft;
    private int contentRight;
    private int contentWidth;
    private int rowsTop;
    private int footerY;
    private int searchWidth;

    public IceysHorseLaneAssistConfigScreen(Screen parent) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.draft = LaneAssistConfig.copyOf(LaneAssistConfig.get());
        if (this.draft.straightJunctions == null) {
            this.draft.straightJunctions = new ArrayList<>();
        }
    }

    @Override
    protected void init() {
        labels.clear();
        contentWidth = Math.min(460, Math.max(160, width - 24));
        contentLeft = (width - contentWidth) / 2;
        contentRight = contentLeft + contentWidth;
        rowsTop = 73;
        footerY = height - 26;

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
                    scrollOffset = 0;
                    statusMessage = null;
                    focusSearch = false;
                    searchCursor = 0;
                    rebuildWidgets();
                }
            })).bounds(tabX, 32, tabWidth, 20).build());
            tabX += tabWidth + tabGap;
        }

        // Search box (filters settings across every category).
        searchWidth = Math.min(230, Math.max(100, contentWidth - 130));
        EditBox box = new EditBox(font, contentLeft, 55, searchWidth, 14,
                Component.translatable(PREFIX + "search"));
        this.searchBox = box;
        box.setHint(Component.translatable(PREFIX + "search.hint"));
        box.setMaxLength(60);
        box.setValue(searchText);
        if (focusSearch) {
            box.setCursorPosition(Math.min(searchCursor, searchText.length()));
        }
        box.setResponder(value -> {
            searchText = value;
            searchQuery = value.trim().toLowerCase(Locale.ROOT);
            scrollOffset = 0;
            statusMessage = null;
            if (this.searchBox != null) {
                focusSearch = true;
                searchCursor = this.searchBox.getCursorPosition();
            }
            if (minecraft != null && minecraft.gui.screen() == this) {
                minecraft.execute(() -> {
                    if (minecraft.gui.screen() == this) {
                        rebuildWidgets();
                    }
                });
            }
        });
        addRenderableWidget(box);

        // Rows: current tab, or every matching setting while searching.
        List<OptionRow> rows = rowsMatchingSearch();
        matchedRowCount = rows.size();
        List<ActionButton> actions = searchQuery.isEmpty() ? actionsFor(category) : List.of();
        int actionReserve = actions.isEmpty() ? 0 : 22;
        int rowsBottom = footerY - 4 - actionReserve;
        int available = Math.max(18, rowsBottom - rowsTop);

        int rowHeight;
        int controlHeight;
        boolean twoLine;
        if (!searchQuery.isEmpty()) {
            int maxVisible = Math.max(1, available / 18);
            scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, rows.size() - maxVisible));
            visibleRowCount = Math.min(rows.size(), maxVisible);
            int shown = Math.max(1, visibleRowCount);
            rowHeight = Math.min(22, Math.max(18, available / shown));
            controlHeight = Math.min(18, rowHeight);
            twoLine = false;
        } else {
            scrollOffset = 0;
            visibleRowCount = rows.size();
            twoLine = !rows.isEmpty() && available >= rows.size() * 28;
            if (twoLine) {
                rowHeight = Math.min(40, available / rows.size());
                controlHeight = Math.max(12, Math.min(18, rowHeight - 12));
            } else {
                rowHeight = Math.max(14, Math.min(22, available / Math.max(1, rows.size())));
                controlHeight = Math.min(18, rowHeight);
            }
        }

        int compactControlWidth = Math.min(170, Math.max(90, contentWidth / 5 * 2));
        int compactLabelWidth = contentWidth - compactControlWidth - 10;
        int end = Math.min(rows.size(), scrollOffset + visibleRowCount);
        int y = rowsTop;
        for (int i = scrollOffset; i < end; i++) {
            OptionRow row = rows.get(i);
            int controlX;
            int controlY;
            int controlW;
            int labelX;
            int labelW;
            int textY;
            if (twoLine) {
                // Title on its own line, control full width underneath.
                labelX = contentLeft;
                labelW = contentWidth;
                textY = y + 1;
                controlX = contentLeft;
                controlY = y + rowHeight - controlHeight - 1;
                controlW = contentWidth;
                labels.add(new LabelRow(labelX, y, labelW, textY, row.labelKey(), row.category(),
                        row.tooltipKey()));
                y += rowHeight;
            } else {
                // Compact side-by-side row (still shows the title; used when height is tight or searching).
                labelX = contentLeft;
                labelW = compactLabelWidth;
                controlX = contentRight - compactControlWidth;
                controlW = compactControlWidth;
                textY = y + (rowHeight - 8) / 2;
                controlY = y + (rowHeight - controlHeight) / 2;
                labels.add(new LabelRow(labelX, y, labelW, textY, row.labelKey(), row.category(),
                        row.tooltipKey()));
                y += rowHeight;
            }
            AbstractWidget control = row.factory().create(controlX, controlY, controlW, controlHeight);
            control.setTooltip(Tooltip.create(Component.translatable(row.tooltipKey())));
            addRenderableWidget(control);
        }

        // Tab-specific action (copy last scan / clear saved junctions).
        statusX = contentLeft;
        statusY = rowsBottom + 6;
        int actionX = contentLeft;
        for (ActionButton action : actions) {
            Button button = Button.builder(action.label(), b -> action.action().run())
                    .bounds(actionX, rowsBottom + 2, Math.min(200, contentWidth), 18).build();
            button.setTooltip(Tooltip.create(Component.translatable(action.tooltipKey())));
            addRenderableWidget(button);
            actionX += Math.min(200, contentWidth) + 8;
            statusX = actionX;
        }
        if (actions.isEmpty()) {
            statusX = contentLeft;
            statusY = footerY;
        }

        // Footer: Reset Tab | Reset All | Cancel | Done.
        int gap = 4;
        int buttonWidth = (contentWidth - gap * 3) / 4;
        int footerX = contentLeft;
        Button resetTab = Button.builder(Component.translatable(PREFIX + "reset_tab"), button ->
                minecraft.execute(() -> {
                    resetCategoryToDefaults(category);
                    statusMessage = null;
                    scrollOffset = 0;
                    rebuildWidgets();
                })).bounds(footerX, footerY, buttonWidth, 20).build();
        resetTab.setTooltip(Tooltip.create(Component.translatable(PREFIX + "reset_tab.tooltip")));
        addRenderableWidget(resetTab);
        footerX += buttonWidth + gap;
        Button resetAll = Button.builder(Component.translatable(PREFIX + "reset"), button ->
                minecraft.execute(() -> {
                    java.util.List<LaneAssistConfig.JunctionMark> savedJunctions = draft.straightJunctions;
                    draft = new LaneAssistConfig.Data();
                    draft.straightJunctions = savedJunctions == null
                            ? new ArrayList<>() : savedJunctions;
                    statusMessage = null;
                    scrollOffset = 0;
                    rebuildWidgets();
                })).bounds(footerX, footerY, buttonWidth, 20).build();
        resetAll.setTooltip(Tooltip.create(Component.translatable(PREFIX + "reset.tooltip")));
        addRenderableWidget(resetAll);
        footerX += buttonWidth + gap;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(footerX, footerY, buttonWidth, 20).build());
        footerX += buttonWidth + gap;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            LaneAssistConfig.apply(draft);
            minecraft.gui.setScreen(parent);
        }).bounds(footerX, footerY, buttonWidth, 20).build());
    }

    @Override
    protected void setInitialFocus() {
        if (focusSearch && searchBox != null) {
            setInitialFocus(searchBox);
            searchBox.setCursorPosition(Math.min(searchCursor, searchBox.getValue().length()));
        } else {
            super.setInitialFocus();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean handled = super.mouseClicked(event, doubleClick);
        focusSearch = searchBox != null && searchBox.isFocused();
        if (focusSearch) {
            searchCursor = searchBox.getCursorPosition();
        }
        return handled;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (matchedRowCount > visibleRowCount && scrollY != 0.0D) {
            int max = matchedRowCount - visibleRowCount;
            int delta = scrollY > 0.0D ? -1 : 1;
            int next = Mth.clamp(scrollOffset + delta, 0, Math.max(0, max));
            if (next != scrollOffset) {
                scrollOffset = next;
                if (searchBox != null) {
                    focusSearch = searchBox.isFocused();
                    searchCursor = searchBox.getCursorPosition();
                }
                minecraft.execute(() -> {
                    if (minecraft.gui.screen() == this) {
                        rebuildWidgets();
                    }
                });
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(extractor, mouseX, mouseY, partialTick);
        extractor.centeredText(font, title, width / 2, 7, WHITE);
        extractor.centeredText(font,
                Component.translatable(PREFIX + "category." + category.key() + ".desc"),
                width / 2, 18, GREY);

        if (!searchQuery.isEmpty() && matchedRowCount > 0) {
            int from = scrollOffset + 1;
            int to = Math.min(matchedRowCount, scrollOffset + visibleRowCount);
            Component info = Component.translatable(PREFIX + "search.count", from, to, matchedRowCount);
            int infoX = contentLeft + searchWidth + 8;
            if (infoX + font.width(info) <= contentRight) {
                extractor.text(font, info, infoX, 58, GREY);
            }
        }

        for (LabelRow row : labels) {
            Component text = Component.translatable(row.labelKey());
            if (!searchQuery.isEmpty()) {
                text = Component.translatable(PREFIX + "category." + row.category().key())
                        .append(" - ").append(text);
            }
            extractor.text(font, text, row.x(), row.textY(), WHITE);
            if (mouseX >= row.x() && mouseX < row.x() + row.width()
                    && mouseY >= row.y() && mouseY < row.y() + 12) {
                extractor.setTooltipForNextFrame(font,
                        Tooltip.splitTooltip(minecraft, Component.translatable(row.tooltipKey())),
                        mouseX, mouseY);
            }
        }
        if (matchedRowCount == 0) {
            extractor.centeredText(font, Component.translatable(PREFIX + "search.none"),
                    width / 2, rowsTop + 8, GREY);
        }
        if (statusMessage != null) {
            int maxWidth = Math.max(0, contentRight - statusX);
            if (maxWidth > 20) {
                extractor.text(font, statusMessage, statusX, statusY, GREEN);
            }
        }
    }

    /** Esc, Cancel and the parent screen's back button all discard the draft. */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private List<OptionRow> rowsMatchingSearch() {
        if (searchQuery.isEmpty()) {
            return rowsFor(category);
        }
        List<OptionRow> matches = new ArrayList<>();
        for (Category option : Category.values()) {
            for (OptionRow row : rowsFor(option)) {
                if (matchesSearch(row, searchQuery)) {
                    matches.add(row);
                }
            }
        }
        return matches;
    }

    private static boolean matchesSearch(OptionRow row, String query) {
        String haystack = (row.labelKey() + " "
                + Component.translatable(row.labelKey()).getString() + " "
                + Component.translatable(row.tooltipKey()).getString() + " "
                + Component.translatable(PREFIX + "category." + row.category().key()).getString())
                .toLowerCase(Locale.ROOT);
        return haystack.contains(query);
    }

    private List<ActionButton> actionsFor(Category selected) {
        return switch (selected) {
            case INTERSECTIONS -> List.of(new ActionButton(
                    Component.translatable(PREFIX + "action.manage_junctions",
                            draft.straightJunctions == null ? 0 : draft.straightJunctions.size()),
                    PREFIX + "action.manage_junctions.tooltip",
                    () -> minecraft.execute(() -> minecraft.gui.setScreen(new JunctionListScreen(this, draft)))),
                    new ActionButton(
                    Component.translatable(PREFIX + "action.clear_junctions",
                            draft.straightJunctions == null ? 0 : draft.straightJunctions.size()),
                    PREFIX + "action.clear_junctions.tooltip",
                    () -> minecraft.execute(() -> {
                        draft.straightJunctions = new ArrayList<>();
                        statusMessage = Component.translatable(PREFIX + "action.junctions_cleared");
                        rebuildWidgets();
                    })));
            case FEEDBACK -> List.of(new ActionButton(
                    Component.translatable(PREFIX + "action.copy_scan"),
                    PREFIX + "action.copy_scan.tooltip",
                    this::copyLastScan));
            case LANE_KEEPING -> List.of(new ActionButton(
                    Component.translatable(PREFIX + "action.road_blocks",
                            draft.extraPathBlocks == null ? 0 : draft.extraPathBlocks.size()),
                    PREFIX + "action.road_blocks.tooltip",
                    () -> minecraft.execute(() -> minecraft.gui.setScreen(new BlockSelectorScreen(this, draft)))));
            default -> List.of();
        };
    }

    private void copyLastScan() {
        String line = LaneAssistController.INSTANCE.lastScanLine();
        if (line == null) {
            statusMessage = Component.translatable(PREFIX + "action.no_scan");
            return;
        }
        minecraft.keyboardHandler.setClipboard(line);
        statusMessage = Component.translatable(PREFIX + "action.scan_copied");
    }

    private void resetCategoryToDefaults(Category selected) {
        LaneAssistConfig.Data defaults = new LaneAssistConfig.Data();
        switch (selected) {
            case OVERVIEW -> {
                draft.dangerousMode = defaults.dangerousMode;
                draft.intersectionsEnabled = defaults.intersectionsEnabled;
                draft.requireCruise = defaults.requireCruise;
            }
            case INTERSECTIONS -> {
                draft.intersectionApproachBlocks = defaults.intersectionApproachBlocks;
                draft.intersectionScanBlocks = defaults.intersectionScanBlocks;
                draft.intersectionScanCells = defaults.intersectionScanCells;
                draft.intersectionDecisionMargin = defaults.intersectionDecisionMargin;
                draft.intersectionMinArmBlocks = defaults.intersectionMinArmBlocks;
                draft.intersectionClearBlocks = defaults.intersectionClearBlocks;
                draft.intersectionMergeBlocks = defaults.intersectionMergeBlocks;
                draft.manualPathMinBlocks = defaults.manualPathMinBlocks;
            }
            case LANE_KEEPING -> {
                draft.lookaheadBlocks = defaults.lookaheadBlocks;
                draft.scanLengthBlocks = defaults.scanLengthBlocks;
                draft.pathGraceTicks = defaults.pathGraceTicks;
                draft.gapBridgeBlocks = defaults.gapBridgeBlocks;
                draft.rampBudgetBlocks = defaults.rampBudgetBlocks;
                draft.maxStepUp = defaults.maxStepUp;
                draft.maxStepDown = defaults.maxStepDown;
                draft.stuckReleaseTicks = defaults.stuckReleaseTicks;
                draft.extraPathBlocks = new ArrayList<>();
                draft.excludedPathBlocks = new ArrayList<>();
            }
            case GEARS -> {
                draft.cornerGearDown = defaults.cornerGearDown;
                draft.cornerGearDownAngle = defaults.cornerGearDownAngle;
                draft.cornerStraightenAngle = defaults.cornerStraightenAngle;
                draft.cornerRestoreTicks = defaults.cornerRestoreTicks;
                draft.cornerShiftCooldownTicks = defaults.cornerShiftCooldownTicks;
                draft.capManualSpeedToGear = defaults.capManualSpeedToGear;
            }
            case FEEDBACK -> {
                draft.showMessages = defaults.showMessages;
                draft.debugLog = defaults.debugLog;
                draft.debugParticles = defaults.debugParticles;
                draft.showHudBadge = defaults.showHudBadge;
                draft.showJunctionMarkers = defaults.showJunctionMarkers;
            }
        }
    }

    private List<OptionRow> rowsFor(Category selected) {
        return switch (selected) {
            case OVERVIEW -> List.of(
                    toggle(selected, "dangerousMode", draft.dangerousMode, value -> draft.dangerousMode = value),
                    toggle(selected, "intersectionsEnabled", draft.intersectionsEnabled,
                            value -> draft.intersectionsEnabled = value),
                    toggle(selected, "requireCruise", draft.requireCruise, value -> draft.requireCruise = value));
            case INTERSECTIONS -> List.of(
                    intSlider(selected, "intersectionApproachBlocks", 2, 32, 1, "unit.blocks",
                            draft.intersectionApproachBlocks, value -> draft.intersectionApproachBlocks = value),
                    intSlider(selected, "intersectionScanBlocks", 16, 128, 4, "unit.blocks",
                            draft.intersectionScanBlocks, value -> draft.intersectionScanBlocks = value),
                    intSlider(selected, "intersectionScanCells", 256, 8192, 128, "unit.cells",
                            draft.intersectionScanCells, value -> draft.intersectionScanCells = value),
                    doubleSlider(selected, "intersectionDecisionMargin", 0.0D, 20.0D, 0.5D, 1, "unit.blocks",
                            draft.intersectionDecisionMargin, value -> draft.intersectionDecisionMargin = value),
                    intSlider(selected, "intersectionMinArmBlocks", 1, 8, 1, "unit.blocks",
                            draft.intersectionMinArmBlocks, value -> draft.intersectionMinArmBlocks = value),
                    doubleSlider(selected, "intersectionClearBlocks", 2.0D, 12.0D, 0.5D, 1, "unit.blocks",
                            draft.intersectionClearBlocks, value -> draft.intersectionClearBlocks = value),
                    intSlider(selected, "intersectionMergeBlocks", 0, 32, 1, "unit.blocks",
                            draft.intersectionMergeBlocks, value -> draft.intersectionMergeBlocks = value),
                    intSlider(selected, "manualPathMinBlocks", 2, 10, 1, "unit.blocks",
                            draft.manualPathMinBlocks, value -> draft.manualPathMinBlocks = value));
            case LANE_KEEPING -> List.of(
                    intSlider(selected, "lookaheadBlocks", 2, 10, 1, "unit.blocks",
                            draft.lookaheadBlocks, value -> draft.lookaheadBlocks = value),
                    intSlider(selected, "scanLengthBlocks", 6, 24, 1, "unit.blocks",
                            draft.scanLengthBlocks, value -> draft.scanLengthBlocks = value),
                    intSlider(selected, "pathGraceTicks", 0, 60, 1, "unit.ticks",
                            draft.pathGraceTicks, value -> draft.pathGraceTicks = value),
                    intSlider(selected, "gapBridgeBlocks", 0, 16, 1, "unit.blocks",
                            draft.gapBridgeBlocks, value -> draft.gapBridgeBlocks = value),
                    intSlider(selected, "rampBudgetBlocks", 0, 8, 1, "unit.blocks",
                            draft.rampBudgetBlocks, value -> draft.rampBudgetBlocks = value),
                    doubleSlider(selected, "maxStepUp", 0.5D, 2.0D, 0.25D, 2, "unit.blocks",
                            draft.maxStepUp, value -> draft.maxStepUp = value),
                    doubleSlider(selected, "maxStepDown", 0.5D, 3.0D, 0.25D, 2, "unit.blocks",
                            draft.maxStepDown, value -> draft.maxStepDown = value),
                    intSlider(selected, "stuckReleaseTicks", 10, 120, 5, "unit.ticks",
                            draft.stuckReleaseTicks, value -> draft.stuckReleaseTicks = value));
            case GEARS -> List.of(
                    toggle(selected, "cornerGearDown", draft.cornerGearDown, value -> draft.cornerGearDown = value),
                    doubleSlider(selected, "cornerGearDownAngle", 5.0D, 45.0D, 1.0D, 0, "unit.degrees",
                            draft.cornerGearDownAngle, value -> draft.cornerGearDownAngle = value),
                    doubleSlider(selected, "cornerStraightenAngle", 2.0D, 30.0D, 1.0D, 0, "unit.degrees",
                            draft.cornerStraightenAngle, value -> draft.cornerStraightenAngle = value),
                    intSlider(selected, "cornerRestoreTicks", 5, 100, 5, "unit.ticks",
                            draft.cornerRestoreTicks, value -> draft.cornerRestoreTicks = value),
                    intSlider(selected, "cornerShiftCooldownTicks", 0, 40, 1, "unit.ticks",
                            draft.cornerShiftCooldownTicks, value -> draft.cornerShiftCooldownTicks = value),
                    toggle(selected, "capManualSpeedToGear", draft.capManualSpeedToGear,
                            value -> draft.capManualSpeedToGear = value));
            case FEEDBACK -> List.of(
                    toggle(selected, "showMessages", draft.showMessages, value -> draft.showMessages = value),
                    toggle(selected, "showHudBadge", draft.showHudBadge, value -> draft.showHudBadge = value),
                    toggle(selected, "showJunctionMarkers", draft.showJunctionMarkers,
                            value -> draft.showJunctionMarkers = value),
                    toggle(selected, "debugLog", draft.debugLog, value -> draft.debugLog = value),
                    toggle(selected, "debugParticles", draft.debugParticles, value -> draft.debugParticles = value));
        };
    }

    private OptionRow toggle(Category selected, String name, boolean initial, Consumer<Boolean> setter) {
        return new OptionRow(selected, optionLabel(name), optionTooltip(name), (x, y, width, height) ->
                CycleButton.onOffBuilder(initial).create(x, y, width, height,
                        Component.translatable(optionLabel(name)),
                        (button, value) -> setter.accept(value)));
    }

    private OptionRow intSlider(Category selected, String name, int min, int max, int step, String unit,
                                int initial, Consumer<Integer> setter) {
        return new OptionRow(selected, optionLabel(name), optionTooltip(name), (x, y, width, height) ->
                new OptionSlider(x, y, width, height, min, max, step, 0, unit, initial,
                        value -> setter.accept((int) Math.round(value))));
    }

    private OptionRow doubleSlider(Category selected, String name, double min, double max, double step, int decimals,
                                   String unit, double initial, Consumer<Double> setter) {
        return new OptionRow(selected, optionLabel(name), optionTooltip(name), (x, y, width, height) ->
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
