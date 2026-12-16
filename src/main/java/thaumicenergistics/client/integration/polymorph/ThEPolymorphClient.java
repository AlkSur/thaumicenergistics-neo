package thaumicenergistics.client.integration.polymorph;

import com.illusivesoulworks.polymorph.api.client.PolymorphWidgets;
import com.illusivesoulworks.polymorph.api.client.widgets.PlayerRecipesWidget;
import thaumicenergistics.common.container.GuiArcaneCraftingTerminal;
import thaumicenergistics.common.container.slot.ArcaneCraftingResultSlot;

/** Polymorph's recipe choice button on the arcane terminal's result slot (S2); loaded only with Polymorph. */
public final class ThEPolymorphClient {
    private ThEPolymorphClient() { }

    public static void register() {
        PolymorphWidgets.getInstance().registerWidget(screen -> {
            if (!(screen instanceof GuiArcaneCraftingTerminal)) return null;
            for (var slot : screen.getMenu().slots) {
                if (slot instanceof ArcaneCraftingResultSlot) return new PlayerRecipesWidget(screen, slot);
            }
            return null;
        });
    }
}
