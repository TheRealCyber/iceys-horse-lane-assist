package icey.laneassist;

import icy.betterhorses.net.BhGears;
import icy.betterhorses.net.BhHorseKind;
import icy.betterhorses.net.IHorseData;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/**
 * Small state badge next to the hotbar while riding a Better Horses horse:
 * Armed, Manual, and speed Capped. Drawn as a HUD element after the hotbar.
 */
public final class LaneAssistHud {

    private static final Identifier ID = Identifier.fromNamespaceAndPath(
            IceysHorseLaneAssist.MOD_ID, "lane_badge");

    private static final int GREEN = 0xFF8CE28C;
    private static final int GOLD = 0xFFFFD866;
    private static final int GREY = 0xFFC8C8C8;
    private static final int BACKGROUND = 0xB0101010;
    private static final int BORDER = 0xE0202020;

    private LaneAssistHud() {}

    public static void register() {
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, ID,
                (extractor, delta) -> render(extractor));
    }

    private static void render(GuiGraphicsExtractor extractor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options == null) {
            return;
        }
        LaneAssistConfig.Data cfg = LaneAssistConfig.get();
        if (!cfg.showHudBadge) {
            return;
        }
        Entity vehicle = mc.player.getControlledVehicle();
        if (!(vehicle instanceof AbstractHorse horse) || !BhHorseKind.managed(horse)
                || horse.getControllingPassenger() != mc.player) {
            return;
        }
        LaneAssistController controller = LaneAssistController.INSTANCE;
        boolean armed = controller.isArmed();
        boolean manual = controller.isManualMode() || controller.isRiderControl();
        boolean keysDown = mc.options.keyUp.isDown() || mc.options.keyDown.isDown()
                || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
        int capGear = GaitPolicy.manualSpeedCapGear(cfg.capManualSpeedToGear,
                IHorseData.of(horse).bh_getGaitGear(), BhGears.TOP_GEAR);
        boolean capActive = capGear > 0 && keysDown;
        if (!armed && !capActive) {
            return;
        }

        Component first;
        int firstColor;
        Component second = null;
        int secondColor = GOLD;
        if (manual) {
            first = Component.translatable("hud.iceys-horse-lane-assist.manual");
            firstColor = GOLD;
            if (capActive) {
                second = cappedGear(capGear);
            } else {
                second = Component.translatable("hud.iceys-horse-lane-assist.off");
                secondColor = GREY;
            }
        } else if (armed) {
            first = Component.translatable("hud.iceys-horse-lane-assist.armed");
            firstColor = GREEN;
            if (!cfg.dangerousMode) {
                second = Component.translatable("hud.iceys-horse-lane-assist.gallop_blocked");
            }
        } else {
            // Lane assist is off, but manual W/A/S/D speed is being capped to
            // the last selected gear.
            first = cappedGear(capGear);
            firstColor = GOLD;
        }

        Font font = mc.font;
        int firstWidth = font.width(first);
        int secondWidth = second == null ? 0 : font.width(second);
        int boxWidth = Math.max(firstWidth, secondWidth) + 10;
        int lineHeight = 10;
        int boxHeight = (second == null ? lineHeight : lineHeight * 2) + 4;

        int guiWidth = extractor.guiWidth();
        int hotbarLeft = guiWidth / 2 - 91;
        int hotbarRight = guiWidth / 2 + 91;
        int hotbarTop = extractor.guiHeight() - 22;
        // Prefer the free space to the right of the hotbar; the offhand slot
        // lives on the left. Fall back to the left, then above the hotbar.
        int x = hotbarRight + 6;
        int y = hotbarTop + 22 - boxHeight;
        if (x + boxWidth > guiWidth - 2) {
            x = hotbarLeft - 6 - boxWidth;
            if (x < 2) {
                x = Math.max(2, (guiWidth - boxWidth) / 2);
                y = Math.max(2, hotbarTop - boxHeight - 4);
            }
        }

        extractor.fill(x - 1, y - 1, x + boxWidth + 1, y + boxHeight + 1, BORDER);
        extractor.fill(x, y, x + boxWidth, y + boxHeight, BACKGROUND);
        int accent = firstColor == GREEN ? GREEN : GOLD;
        extractor.fill(x, y, x + 2, y + boxHeight, accent);
        extractor.text(font, first, x + 6, y + 2, firstColor, true);
        if (second != null) {
            extractor.text(font, second, x + 6, y + 2 + lineHeight, secondColor, true);
        }
    }

    private static Component cappedGear(int gear) {
        return Component.translatable("hud.iceys-horse-lane-assist.capped_gear",
                Component.translatable("message.icys-better-horses.gait."
                        + GaitPolicy.gaitName(gear)));
    }
}
