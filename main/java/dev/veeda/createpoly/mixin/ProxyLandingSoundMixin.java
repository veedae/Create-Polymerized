package dev.veeda.createpoly.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class ProxyLandingSoundMixin {
    @Inject(
            method = "playBlockFallSound",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/level/block/SoundType;getFallSound()Lnet/minecraft/sounds/SoundEvent;"))
    private void createpolyLanding(CallbackInfo ci, @Local BlockState state, @Local SoundType type) {
        if ((Object) this instanceof ServerPlayer player) PolymerProxySounds.land(player, state, type);
    }
}
