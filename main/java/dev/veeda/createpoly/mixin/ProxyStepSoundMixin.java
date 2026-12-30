package dev.veeda.createpoly.mixin;

import com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class ProxyStepSoundMixin {
    @Inject(method = "playStepSound", at = @At("HEAD"))
    private void createpolyStep(BlockPos pos, BlockState state, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) PolymerProxySounds.step(player, state, false);
    }

    @Inject(method = "playCombinationStepSounds", at = @At("HEAD"))
    private void createpolyCombinedStep(BlockState top, BlockState below, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) PolymerProxySounds.step(player, top, false);
    }

    @Inject(method = "playMuffledStepSound", at = @At("HEAD"))
    private void createpolyMuffledStep(BlockState state, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) PolymerProxySounds.step(player, state, true);
    }
}
