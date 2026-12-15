package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.List;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.network.LargeFactoryCatalogPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class LargeFactoryCatalogClient {
    private static final CatalogAssembly PENDING = new CatalogAssembly();
    private static List<LargeFactoryDisplayRecipe> recipes = List.of();

    private LargeFactoryCatalogClient() {}

    public static List<LargeFactoryDisplayRecipe> recipes() { return recipes; }

    public static void accept(LargeFactoryCatalogPacket packet, RegistryAccess registries) {
        var data = PENDING.accept(packet.revision(), packet.part(), packet.parts(), packet.data());
        if (data == null) return;
        var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), registries);
        try {
            recipes = LargeFactoryCatalogCodec.read(buffer);
        } finally {
            buffer.release();
        }
        changed();
    }

    private static void changed() {
        if (ModList.get().isLoaded("jei")) com.moakiee.ae2lt.integration.jei.JEIPlugin.onRecipesChanged();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PENDING.clear();
        recipes = List.of();
        changed();
    }
}
