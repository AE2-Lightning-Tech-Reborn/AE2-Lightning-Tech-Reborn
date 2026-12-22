package com.moakiee.ae2lt.client.railgun;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;

/**
 * Renders a compact charge-progress bolt + 3 tier lock-in pips beside the
 * crosshair while the player is holding right-click on the railgun.
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunHudRenderer {

    private static final Identifier EMPTY_TEX = Identifier.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/hud/lightning_charging_bar.png");
    private static final Identifier FULL_TEX = Identifier.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/hud/lightning_charging_bar_full.png");

    private static final int ICON_W = 13;
    private static final int ICON_H = 19;
    /** Horizontal gap between the crosshair center and the icon's left edge. */
    private static final int CROSSHAIR_OFFSET_X = 10;

    private RailgunHudRenderer() {}

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        if (!mc.player.isUsingItem()) return;
        ItemStack stack = mc.player.getUseItem();
        if (!(stack.getItem() instanceof ElectromagneticRailgunItem)) return;

        long ticks = stack.getOrDefault(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), 0L);
        int t1 = RailgunDefaults.CHARGE_TICKS_TIER1;
        int t2 = RailgunDefaults.CHARGE_TICKS_TIER2;
        int t3 = RailgunDefaults.CHARGE_TICKS_TIER3;
        float progress = Math.min(1.0f, (float) ticks / (float) t3);

        GuiGraphicsExtractor gfx = e.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int x = w / 2 + CROSSHAIR_OFFSET_X;
        int y = (h - ICON_H) / 2;

        // Subtle pulsing overcharge aura behind the bolt when Tier 3 (MAX) is locked
        if (ticks >= t3 && mc.level != null) {
            float pulse = 0.55F + 0.45F * (float) Math.sin((mc.level.getGameTime()
                    + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * 0.55D);
            int glowAlpha = Math.round(64 * pulse);
            int auraColor = (glowAlpha << 24) | 0xFF48A8;
            GuiSprite.HUD_RAILGUN_AURA.overlayTintedArgb(gfx, x - 1, y - 1, ICON_W + 2, ICON_H + 2, auraColor);
        }

        // Empty bolt as the always-visible background.
        gfx.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, EMPTY_TEX, x, y, 0, 0, ICON_W, ICON_H, ICON_W, ICON_H);

        // Reveal the lit bolt from the bottom up.
        int filledH = Math.round(ICON_H * progress);
        if (filledH > 0) {
            int emptyTop = ICON_H - filledH;
            gfx.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, FULL_TEX, x, y + emptyTop, 0, emptyTop, ICON_W, filledH, ICON_W, ICON_H);
        }

        // 3 compact tier lock-in pips stacked vertically on the right of the bolt
        int pipX = x + ICON_W + 2;
        drawTierPip(gfx, pipX, y + 14, ticks >= t1, 0xFF45E8FF);
        drawTierPip(gfx, pipX, y + 8,  ticks >= t2, 0xFFC86BFF);
        drawTierPip(gfx, pipX, y + 2,  ticks >= t3, 0xFFFF52A8);

        ensureUserStillUsing(mc.player, stack);
    }

    private static void drawTierPip(GuiGraphicsExtractor gfx, int x, int y, boolean lit, int litColor) {
        if (lit) {
            GuiSprite.HUD_RAILGUN_PIP_ON.overlayTinted(gfx, x, y, 2, 3, litColor);
        } else {
            GuiSprite.HUD_RAILGUN_PIP_OFF.overlay(gfx, x, y, 2, 3);
        }
    }

    private static void ensureUserStillUsing(LivingEntity user, ItemStack stack) {
        // No-op; placeholder hook for future state validation.
    }
}
