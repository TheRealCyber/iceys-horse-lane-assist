package icey.laneassist;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class IceysHorseLaneAssistClient implements ClientModInitializer {

    public static KeyMapping LANE_KEY;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(IceysHorseLaneAssist.MOD_ID, "general"));

        LANE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.iceys-horse-lane-assist.toggle",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_L,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(LaneAssistController.INSTANCE::tick);
    }
}
