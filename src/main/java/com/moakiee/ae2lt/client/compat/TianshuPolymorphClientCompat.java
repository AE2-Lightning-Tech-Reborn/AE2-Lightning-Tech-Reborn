package com.moakiee.ae2lt.client.compat;

import com.illusivesoulworks.polymorph.api.client.PolymorphWidgets;
import com.moakiee.ae2lt.client.tianshu.TianshuCraftingTermScreen;
import com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen;
import net.neoforged.fml.ModList;

/** Client registration kept separate so Polymorph remains a genuinely optional dependency. */
final class TianshuPolymorphClientCompat {
    static void register() {
        boolean polyengLoaded = ModList.get().isLoaded("polyeng");
        PolymorphWidgets.getInstance().registerWidget(screen -> {
            if (polyengLoaded && screen instanceof TianshuPatternEncodingTermScreen<?> tianshu) {
                return new TianshuPatternTerminalWidget(tianshu);
            }
            if (screen instanceof TianshuCraftingTermScreen<?> crafting) {
                return new TianshuCraftingTerminalWidget(crafting, polyengLoaded);
            }
            return null;
        });
    }

    private TianshuPolymorphClientCompat() {
    }
}
