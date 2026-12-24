package icey.laneassist;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu entrypoint. Only loaded by Mod Menu when it is installed; Mod Menu
 * itself is an optional dependency.
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return IceysHorseLaneAssistConfigScreen::new;
    }
}
