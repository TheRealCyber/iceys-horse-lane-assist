package icey.laneassist;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class IceysHorseLaneAssist implements ModInitializer {

    public static final String MOD_ID = "iceys-horse-lane-assist";
    public static final Logger LOGGER = LoggerFactory.getLogger("IceysHorseLaneAssist");

    @Override
    public void onInitialize() {
        LaneAssistConfig.load();
    }
}
