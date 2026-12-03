package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.menu.TianshuWirelessMenu;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The common packet guard must not link optional WTLib classes when the mod is absent. */
@GameTestHolder("ae2lt_wireless_guard_absent")
@PrefixGameTestTemplate(false)
public final class TianshuWirelessMenuAbsentGameTests {
    @GameTest(template = "workstation_test")
    public static void ordinaryContainerRemainsUsableWithoutWtlib(GameTestHelper helper) {
        helper.assertTrue(!ModList.get().isLoaded("ae2wtlib"), "this regression requires WTLib to be absent");
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "AbsentGuard"));
        var menu = player.containerMenu;
        helper.assertTrue(TianshuWirelessMenu.acceptPacket(player), "ordinary inventory must remain accepted");
        helper.assertTrue(player.containerMenu == menu, "ordinary container must not be closed");
        helper.succeed();
    }
}
