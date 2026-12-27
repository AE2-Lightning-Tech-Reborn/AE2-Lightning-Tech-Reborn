package com.moakiee.ae2lt.mixin;

import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class ArcWorkReplacementMixin {
    // Data packs can target vanilla blocks. Neighbor notifications miss silent replacement and piston moves.
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void ae2lt$forgetArcWork(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
        var old = cir.getReturnValue();
        if (old != null && old.getBlock() != state.getBlock()
                && ((LevelChunk) (Object) this).getLevel() instanceof ServerLevel level) {
            WorldArcTickManager.replaced(level, pos);
        }
    }
}
