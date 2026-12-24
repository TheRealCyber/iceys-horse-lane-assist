package icey.laneassist;

import icey.laneassist.path.PathProbe;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Block selector for what counts as road: search every registered block by
 * name/id (typing "stone" shows stone, stone bricks, ...), add blocks to the
 * rider's own road list, or exclude a built-in default. Edits the settings
 * draft's {@code extraPathBlocks} / {@code excludedPathBlocks}; nothing is
 * applied (or saved) until Done on the settings screen.
 */
public final class BlockSelectorScreen extends Screen {

    private static final String PREFIX = "config.iceys-horse-lane-assist.blocks.";
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA0A0A0;
    private static final int GREEN = 0xFF8CE28C;
    private static final int RED = 0xFFFF8080;
    private static final int ROW_HEIGHT = 24;

    private record Entry(Identifier id, String idStr, String name, String searchText, Block block) {}

    private enum RowState { CUSTOM, EXCLUDED, DEFAULT_PATH, RAMP, NONE }

    private static List<Entry> ENTRIES;

    private final Screen parent;
    private final LaneAssistConfig.Data draft;

    private String searchText = "";
    private String searchQuery = "";
    private int searchCursor;
    private boolean focusSearch;
    private EditBox searchBox;
    private int scrollOffset;
    private int visibleCount;
    private int filteredCount;
    private Component statusMessage;

    private int contentLeft;
    private int contentRight;
    private int contentWidth;
    private int rowsTop;
    private int footerY;

    private final List<Entry> rowEntries = new ArrayList<>();
    private final List<Integer> rowYs = new ArrayList<>();

    public BlockSelectorScreen(Screen parent, LaneAssistConfig.Data draft) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.draft = draft;
        if (draft.extraPathBlocks == null) {
            draft.extraPathBlocks = new ArrayList<>();
        }
        if (draft.excludedPathBlocks == null) {
            draft.excludedPathBlocks = new ArrayList<>();
        }
    }

    private static List<Entry> entries() {
        if (ENTRIES == null) {
            List<Entry> built = new ArrayList<>();
            for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
                String idStr = id.toString();
                if (idStr.equals("minecraft:air") || idStr.equals("minecraft:cave_air")
                        || idStr.equals("minecraft:void_air")) {
                    continue;
                }
                Block block = BuiltInRegistries.BLOCK.getValue(id);
                String name = block.getName().getString();
                built.add(new Entry(id, idStr, name,
                        (name + " " + idStr).toLowerCase(Locale.ROOT), block));
            }
            built.sort(Comparator.comparing(Entry::idStr));
            ENTRIES = built;
        }
        return ENTRIES;
    }

    private List<Entry> filteredEntries() {
        if (searchQuery.isEmpty()) {
            return entries();
        }
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : entries()) {
            if (entry.searchText().contains(searchQuery)) {
                matches.add(entry);
            }
        }
        return matches;
    }

    private RowState stateOf(Entry entry) {
        if (draft.excludedPathBlocks.contains(entry.idStr())) {
            return RowState.EXCLUDED;
        }
        if (draft.extraPathBlocks.contains(entry.idStr())) {
            return RowState.CUSTOM;
        }
        if (entry.block() == Blocks.DIRT_PATH
                || entry.block().defaultBlockState().is(PathProbe.PATH_BLOCKS)) {
            return RowState.DEFAULT_PATH;
        }
        if (entry.block() instanceof SlabBlock || entry.block() instanceof StairBlock) {
            return RowState.RAMP;
        }
        return RowState.NONE;
    }

    @Override
    protected void init() {
        rowEntries.clear();
        rowYs.clear();
        contentWidth = Math.min(460, Math.max(160, width - 24));
        contentLeft = (width - contentWidth) / 2;
        contentRight = contentLeft + contentWidth;
        rowsTop = 62;
        footerY = height - 26;

        EditBox box = new EditBox(font, contentLeft, 30, contentWidth, 16,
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

        List<Entry> filtered = filteredEntries();
        filteredCount = filtered.size();
        int available = Math.max(ROW_HEIGHT, footerY - 16 - rowsTop);
        visibleCount = Math.max(1, available / ROW_HEIGHT);
        scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, filtered.size() - visibleCount));

        int end = Math.min(filtered.size(), scrollOffset + visibleCount);
        int y = rowsTop;
        for (int i = scrollOffset; i < end; i++) {
            Entry entry = filtered.get(i);
            RowState state = stateOf(entry);
            rowEntries.add(entry);
            rowYs.add(y);
            Button button = Button.builder(buttonLabel(state), b -> minecraft.execute(() -> toggle(entry)))
                    .bounds(contentRight - 96, y + 2, 94, 20).build();
            addRenderableWidget(button);
            y += ROW_HEIGHT;
        }

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(contentRight - 100, footerY, 100, 20).build());
    }

    private Component buttonLabel(RowState state) {
        return Component.translatable(switch (state) {
            case CUSTOM -> PREFIX + "btn_remove";
            case EXCLUDED -> PREFIX + "btn_restore";
            case DEFAULT_PATH -> PREFIX + "btn_exclude";
            case RAMP, NONE -> PREFIX + "btn_add";
        });
    }

    private void toggle(Entry entry) {
        switch (stateOf(entry)) {
            case CUSTOM -> {
                draft.extraPathBlocks.remove(entry.idStr());
                statusMessage = Component.translatable(PREFIX + "removed", entry.name());
            }
            case EXCLUDED -> {
                draft.excludedPathBlocks.remove(entry.idStr());
                statusMessage = Component.translatable(PREFIX + "restored", entry.name());
            }
            case DEFAULT_PATH -> {
                draft.excludedPathBlocks.add(entry.idStr());
                statusMessage = Component.translatable(PREFIX + "excluded", entry.name());
            }
            case RAMP, NONE -> {
                draft.extraPathBlocks.add(entry.idStr());
                statusMessage = Component.translatable(PREFIX + "added", entry.name());
            }
        }
        rebuildWidgets();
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
        int max = Math.max(0, filteredCount - visibleCount);
        if (max > 0 && scrollY != 0.0D) {
            int next = Mth.clamp(scrollOffset + (scrollY > 0.0D ? -1 : 1), 0, max);
            if (next != scrollOffset) {
                scrollOffset = next;
                if (searchBox != null) {
                    focusSearch = searchBox.isFocused();
                    searchCursor = searchBox.getCursorPosition();
                }
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(extractor, mouseX, mouseY, partialTick);
        extractor.centeredText(font, title, width / 2, 7, WHITE);
        extractor.centeredText(font, Component.translatable(PREFIX + "desc"), width / 2, 18, GREY);
        extractor.text(font, Component.translatable(PREFIX + "counts",
                draft.extraPathBlocks.size(), draft.excludedPathBlocks.size()), contentLeft, 50, GREY);

        if (filteredCount == 0) {
            extractor.centeredText(font, Component.translatable(PREFIX + "none"), width / 2, rowsTop + 8, GREY);
        } else {
            int maxTextWidth = Math.max(40, contentRight - 104 - contentLeft);
            for (int i = 0; i < rowEntries.size(); i++) {
                Entry entry = rowEntries.get(i);
                RowState state = stateOf(entry);
                String plain = entry.name() + " (" + entry.idStr() + ") — " + stateLabel(state).getString();
                String shown = font.plainSubstrByWidth(plain, maxTextWidth);
                int color = switch (state) {
                    case CUSTOM -> GREEN;
                    case EXCLUDED -> RED;
                    case NONE -> GREY;
                    default -> WHITE;
                };
                extractor.text(font, Component.literal(shown), contentLeft, rowYs.get(i) + 8, color);
            }
        }
        if (statusMessage != null) {
            extractor.text(font, statusMessage, contentLeft, footerY - 14, GREEN);
        } else if (filteredCount > visibleCount) {
            int to = Math.min(filteredCount, scrollOffset + visibleCount);
            extractor.text(font, Component.literal((scrollOffset + 1) + "-" + to + " / " + filteredCount),
                    contentLeft, footerY - 14, GREY);
        }
    }

    private Component stateLabel(RowState state) {
        return Component.translatable(switch (state) {
            case CUSTOM -> PREFIX + "state_custom";
            case EXCLUDED -> PREFIX + "state_excluded";
            case DEFAULT_PATH -> PREFIX + "state_road";
            case RAMP -> PREFIX + "state_ramp";
            case NONE -> PREFIX + "state_none";
        });
    }

    /** Esc and Done both return to the settings screen (the draft is kept; Done there saves). */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
