package dev.veeda.createpoly.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.zurrtum.create.infrastructure.polymer.effects.PolymerBlockParticles;
import com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeClients;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerLevel.class)
public abstract class BreakParticlesNativeMixin {

    @WrapMethod(method = "levelEvent(Lnet/minecraft/world/entity/Entity;ILnet/minecraft/core/BlockPos;I)V")
    private void copycatBreakMaterial(Entity excluded, int event, BlockPos pos, int data, Operation<Void> original) {
        if (!PolymerProxySounds.breaks(event)) {
            original.call(excluded, event, pos, data);
            return;
        }
        BlockState source = Block.stateById(data);
        BlockState material = PolymerBlockParticles.material((ServerLevel) (Object) this, pos, source);
        original.call(excluded, event, pos, Block.getId(material));
        if (excluded instanceof ServerPlayer breaker && !PolymerNativeClients.isNative(breaker))
            PolymerProxySounds.breaker(breaker, event, pos, source, material);
    }
}
