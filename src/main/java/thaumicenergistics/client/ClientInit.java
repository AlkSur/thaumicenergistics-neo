package thaumicenergistics.client;

import appeng.api.client.AEKeyRendering;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import thaumicenergistics.ThaumicEnergistics;
import thaumicenergistics.common.integration.appeng.AEssentiaKey;
import thaumicenergistics.common.integration.appeng.AEssentiaKeyType;

public final class ClientInit {
    private ClientInit() {}

    public static void onClientSetup(FMLClientSetupEvent event) {
        NeoForge.EVENT_BUS.register(EssentiaTerminalInputHandler.class);
        NeoForge.EVENT_BUS.register(TerminalThaumometerScanning.class);
        if (net.neoforged.fml.ModList.get().isLoaded("polymorph")) {
            try {
                thaumicenergistics.client.integration.polymorph.ThEPolymorphClient.register();
            } catch (LinkageError e) {
                ThaumicEnergistics.LOG.warn("Polymorph recipe choices unavailable in the arcane terminal", e);
            }
        }
        event.enqueueWork(() -> {
            AEKeyRendering.register(
                    AEssentiaKeyType.INSTANCE,
                    AEssentiaKey.class,
                    new EssentiaKeyRenderHandler()
            );
            ThaumicEnergistics.LOG.info("EssentiaKeyRenderHandler registered successfully!");
        });
    }
}
