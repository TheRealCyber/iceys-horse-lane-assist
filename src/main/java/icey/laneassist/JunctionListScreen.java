package icey.laneassist;

import icey.laneassist.path.IntersectionScanner;
import icey.laneassist.path.LanePath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * List of junctions remembered as "always go straight" (or with a preferred
 * heading), opened from the settings screen's Junctions tab. Each row shows
 * the junction's dimension and position and its decision; the decision button
 * toggles between straight and the first scanned arm heading for that
 * junction, and Remove forgets just that junction. Everything edits the
 * settings draft - nothing is saved until Done on the settings screen.
 */
public final class JunctionListScreen extends Screen {

    private static final String PREFIX = "config.iceys-horse-lane-assist.junctions.";
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA0A0A0;
    private static final int GREEN = 0xFF8CE28C;
    private static final int ROW_HEIGHT = 24;

    private final Screen parent;
    private final LaneAssistConfig.Data draft;

    private int scrollOffset;
    private int visibleCount;
    private Component statusMessage;

    private int contentLeft;
    private int contentRight;
    private int contentWidth;
    private int rowsTop;
    private int footerY;

    private final List<LaneAssistConfig.JunctionMark> rowMarks = new ArrayList<>();
    private final List<Integer> rowYs = new ArrayList<>();

    public JunctionListScreen(Screen parent, LaneAssistConfig.Data draft) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.draft = draft;
    }

    private List<LaneAssistConfig.JunctionMark> marks() {
        return draft.straightJunctions == null ? List.of() : draft.straightJunctions;
    }

    @Override
    protected void init() {
        rowMarks.clear();
        rowYs.clear();
        contentWidth = Math.min(460, Math.max(160, width - 24));
        contentLeft = (width - contentWidth) / 2;
        contentRight = contentLeft + contentWidth;
        rowsTop = 64;
        footerY = height - 26;

        List<LaneAssistConfig.JunctionMark> marks = marks();
        int available = Math.max(ROW_HEIGHT, footerY - 16 - rowsTop);
        visibleCount = Math.max(1, available / ROW_HEIGHT);
        scrollOffset = Mth.clamp(scrollOffset, 0, Math.max(0, marks.size() - visibleCount));

        int end = Math.min(marks.size(), scrollOffset + visibleCount);
        int y = rowsTop;
        for (int i = scrollOffset; i < end; i++) {
            LaneAssistConfig.JunctionMark mark = marks.get(i);
            rowMarks.add(mark);
            rowYs.add(y);
            Button mode = Button.builder(modeLabel(mark), button -> minecraft.execute(() -> cycleDecision(mark)))
                    .bounds(contentRight - 176, y + 2, 88, 20).build();
            addRenderableWidget(mode);
            Button remove = Button.builder(CommonComponents.GUI_REMOVE, button -> minecraft.execute(() -> {
                if (draft.straightJunctions != null) {
                    draft.straightJunctions.remove(mark);
                }
                statusMessage = Component.translatable(PREFIX + "removed");
                rebuildWidgets();
            })).bounds(contentRight - 82, y + 2, 80, 20).build();
            addRenderableWidget(remove);
            y += ROW_HEIGHT;
        }

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(contentRight - 100, footerY, 100, 20).build());
    }

    private Component modeLabel(LaneAssistConfig.JunctionMark mark) {
        return mark.preferredYaw == null
                ? Component.translatable(PREFIX + "mode_straight")
                : Component.translatable(PREFIX + "mode_yaw", formatYaw(mark.preferredYaw));
    }

    private void cycleDecision(LaneAssistConfig.JunctionMark mark) {
        if (mark.preferredYaw != null) {
            mark.preferredYaw = null;
            statusMessage = Component.translatable(PREFIX + "now_straight");
        } else {
            List<IntersectionScanner.Arm> arms = armsFor(mark);
            if (arms.isEmpty()) {
                statusMessage = Component.translatable(PREFIX + "no_arms");
                return;
            }
            mark.preferredYaw = arms.get(0).yaw();
            statusMessage = Component.translatable(PREFIX + "now_yaw", formatYaw(mark.preferredYaw));
        }
        rebuildWidgets();
    }

    /** Scanned arms for a saved junction, from the controller's last seen scan when it matches. */
    private static List<IntersectionScanner.Arm> armsFor(LaneAssistConfig.JunctionMark mark) {
        IntersectionScanner.Scan scan = LaneAssistController.INSTANCE.lastSeenScan();
        if (scan == null) {
            return List.of();
        }
        LanePath.GridPos at = scan.junction().at();
        double dx = at.x() - mark.x;
        double dz = at.z() - mark.z;
        boolean same = Math.abs(at.y() - mark.y) <= LaneAssistConfig.JUNCTION_MATCH_Y
                && dx * dx + dz * dz <= LaneAssistConfig.JUNCTION_MATCH_RADIUS * LaneAssistConfig.JUNCTION_MATCH_RADIUS;
        return same ? scan.arms() : List.of();
    }

    private static String formatYaw(Float yaw) {
        return String.format(Locale.ROOT, "%.0f", yaw.doubleValue());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int max = Math.max(0, marks().size() - visibleCount);
        if (max > 0 && scrollY != 0.0D) {
            int next = Mth.clamp(scrollOffset + (scrollY > 0.0D ? -1 : 1), 0, max);
            if (next != scrollOffset) {
                scrollOffset = next;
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

        List<LaneAssistConfig.JunctionMark> marks = marks();
        if (marks.isEmpty()) {
            extractor.centeredText(font, Component.translatable(PREFIX + "empty"), width / 2, rowsTop + 8, GREY);
        } else {
            int maxTextWidth = Math.max(40, contentRight - 186 - contentLeft);
            for (int i = 0; i < rowMarks.size(); i++) {
                LaneAssistConfig.JunctionMark mark = rowMarks.get(i);
                Component decision = mark.preferredYaw == null
                        ? Component.translatable(PREFIX + "decision_straight")
                        : Component.translatable(PREFIX + "decision_yaw", formatYaw(mark.preferredYaw));
                String plain = shortDimension(mark.dimension) + "  "
                        + mark.x + "," + mark.y + "," + mark.z + "  " + decision.getString();
                String shown = font.plainSubstrByWidth(plain, maxTextWidth);
                extractor.text(font, Component.literal(shown), contentLeft, rowYs.get(i) + 8, WHITE);
            }
            if (marks.size() > visibleCount) {
                extractor.text(font, Component.literal((scrollOffset + 1) + "-" + Math.min(marks.size(), scrollOffset + visibleCount) + " / " + marks.size()),
                        contentLeft, footerY - 14, GREY);
            }
        }
        if (statusMessage != null) {
            extractor.text(font, statusMessage, contentLeft, footerY - 14, GREEN);
        }
    }

    private static String shortDimension(String dimension) {
        if (dimension == null || dimension.isEmpty()) {
            return "?";
        }
        int colon = dimension.indexOf(':');
        return colon >= 0 && colon + 1 < dimension.length() ? dimension.substring(colon + 1) : dimension;
    }

    /** Esc and Done both return to the settings screen (the draft is kept; Done there saves). */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
