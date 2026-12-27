package com.moakiee.ae2lt.menu;

import static org.junit.jupiter.api.Assertions.*;

import com.moakiee.ae2lt.crafting.timewheel.DispatchWaitMenu;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

class TerminalActionCodecTest {
    @Test
    void menuActionsPreserveTextSlotSentinelsAndJobSerials() {
        roundTrip(SmartFilterEditor.Edit.STREAM_CODEC,
                new SmartFilterEditor.Edit(18, "add", -1, 8, "nbt", "", "tag[0]", "string", "水", false));
        roundTrip(TianshuCraftingTermMenu.Rename.STREAM_CODEC, new TianshuCraftingTermMenu.Rename(4, "铁砧"));
        roundTrip(PersonalSupply.Edit.STREAM_CODEC, new PersonalSupply.Edit("set", 3, 16, 32, 64, 5, -1, 7, 1L << 40, "minecraft:water"));
        roundTrip(DispatchWaitMenu.Request.STREAM_CODEC, new DispatchWaitMenu.Request(42, Long.MAX_VALUE, 128, 33));
    }

    private static <T> void roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            codec.encode(buffer, value);
            assertEquals(value, codec.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
    }
}
