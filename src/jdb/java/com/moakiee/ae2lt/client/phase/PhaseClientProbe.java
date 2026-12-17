package com.moakiee.ae2lt.client.phase;

import java.nio.file.Files;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.tiangong.PhaseSession;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseClientProbe {
    private static int ticks, stage, wait;
    private static volatile boolean equipped;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("ae2lt.phaseProbe") || stage < 0) return;
        var mc = Minecraft.getInstance();
        if (++ticks > 2400) {
            finish(mc, "Timeout " + stage + " " + mc.screen);
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || wait-- > 0) return;
        var server = mc.getSingleplayerServer();
        switch (stage) {
            case 0 -> {
                if (mc.screen != null) return;
                var uuid = mc.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    var pos = player.blockPosition().east(2);
                    player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
                    player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.TIANGONG.toStack());
                    player.getInventory().add(ModItems.PHASE_MODULE.toStack());
                    player.getInventory().add(ModItems.MACE_FORM_MODULE.toStack());
                    var be = (OverloadDeviceWorkbenchBlockEntity) player.level().getBlockEntity(pos);
                    PhaseSession.open(player, be, false);
                    equipped = true;
                });
                stage++;
                wait = 25;
            }
            case 1 -> {
                if (!equipped || !(mc.screen instanceof PhaseScreen screen)) return;
                Screenshot.grab(mc.gameDirectory, "gear.png", mc.getMainRenderTarget(), ignored -> {});
                screen.onClose();
                wait = 12;
                stage++;
            }
            case 2 -> {
                PhaseKeys.WHEEL.setDown(true);
                stage++;
                wait = 25;
            }
            case 3 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                Screenshot.grab(mc.gameDirectory, "wheel.png", mc.getMainRenderTarget(), ignored -> {});
                wheel.mouseScrolled(0, 0, 0, -1);
                wait = 12;
                stage++;
            }
            case 4 -> {
                if (!(mc.screen instanceof PhaseWheel wheel)) return;
                Screenshot.grab(mc.gameDirectory, "page2.png", mc.getMainRenderTarget(), ignored -> {});
                wheel.onClose();
                PhaseKeys.WHEEL.setDown(false);
                wait = 12;
                stage++;
            }
            default -> finish(mc, "PASS");
        }
    }

    private static void finish(Minecraft mc, String result) throws Exception {
        Files.writeString(mc.gameDirectory.toPath().resolve("phase-result.txt"), result);
        System.out.println("PHASE_QA " + result);
        stage = -1;
        mc.stop();
    }
}
