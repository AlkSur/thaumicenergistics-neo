package thaumicenergistics.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import thaumicenergistics.ThaumicEnergistics;

/** Client-only entry point: the Mods list gets a Config button for the server config. */
@Mod(value = ThaumicEnergistics.MODID, dist = Dist.CLIENT)
public final class ThaumicEnergisticsClient {
    public ThaumicEnergisticsClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
