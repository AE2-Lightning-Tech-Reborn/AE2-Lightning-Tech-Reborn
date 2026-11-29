package com.moakiee.ae2lt.integration.jade;

import com.moakiee.ae2lt.block.PigmeeCrystalCatalyzerBlock;
import com.moakiee.ae2lt.blockentity.FirmamentConversionCoreBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningCollectorBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin("ae2lt")
public class AE2LTJadePlugin implements IWailaPlugin {
    // Keep AE2LT-owned Jade providers in this package so addon-specific tooltip
    // code stays separate from AE2's own Jade/WTHIT/TOP abstraction layer.
    private static final LightningCollectorJadeProvider LIGHTNING_COLLECTOR_PROVIDER = new LightningCollectorJadeProvider();
    private static final FirmamentConversionCoreJadeProvider FIRMAMENT_CONVERSION_CORE_PROVIDER =
            new FirmamentConversionCoreJadeProvider();
    private static final FrequencyCardWirelessNodeJadeProvider FREQUENCY_CARD_WIRELESS_NODE_PROVIDER =
            new FrequencyCardWirelessNodeJadeProvider();
    private static final WirelessEnergyJadeProvider WIRELESS_ENERGY_PROVIDER = new WirelessEnergyJadeProvider();

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(new LightningCollectorJadeProvider.DataProvider(), LightningCollectorBlockEntity.class);
        registration.registerBlockDataProvider(new FirmamentConversionCoreJadeProvider.DataProvider(), FirmamentConversionCoreBlockEntity.class);
        // Frequency-card entrances may belong to AE2LT machines, third-party AE
        // devices, centre cables, or sided cable-bus parts. Register at the BE
        // base type and let the provider's exact hit-based resolver filter them.
        registration.registerBlockDataProvider(new FrequencyCardWirelessNodeJadeProvider.DataProvider(), BlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(new PigmeeCrystalCatalyzerJadeProvider(), PigmeeCrystalCatalyzerBlock.class);
        registration.registerBlockComponent(LIGHTNING_COLLECTOR_PROVIDER, Block.class);
        registration.registerBlockComponent(FIRMAMENT_CONVERSION_CORE_PROVIDER, Block.class);
        registration.registerBlockComponent(FREQUENCY_CARD_WIRELESS_NODE_PROVIDER, Block.class);
        registration.registerBlockComponent(WIRELESS_ENERGY_PROVIDER, Block.class);
    }
}
