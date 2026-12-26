package com.github.noamm9.nexclusive.mixins;

import com.github.noamm9.nexclusive.features.impl.nexclusive.SSAimHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Priority 900 runs before NoammAddons' MixinButtonBlock (1000) so hidden SS buttons stay empty even with Secrets button expansion.
@Mixin(value = ButtonBlock.class, priority = 900)
public class MixinButtonBlock {
    @Inject(method = "getShape", at = @At("HEAD"), cancellable = true)
    private void hideWrongSSButtonShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (SSAimHelper.shouldHideButtonHitbox(pos)) {
            cir.setReturnValue(Shapes.empty());
        }
    }
}
