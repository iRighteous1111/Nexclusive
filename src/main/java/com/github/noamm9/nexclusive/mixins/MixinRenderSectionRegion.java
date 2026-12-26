package com.github.noamm9.nexclusive.mixins;

import com.github.noamm9.nexclusive.features.impl.nexclusive.SSAimHelper;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RenderSectionRegion.class)
public abstract class MixinRenderSectionRegion {
    @Inject(method = "getBlockState", at = @At("RETURN"), cancellable = true)
    private void replaceSSButtonRenderState(BlockPos pos, CallbackInfoReturnable<BlockState> cir) {
        BlockState original = cir.getReturnValue();
        BlockState replaced = SSAimHelper.getButtonRenderState(pos.getX(), pos.getY(), pos.getZ(), original);
        if (replaced != original) cir.setReturnValue(replaced);
    }
}
