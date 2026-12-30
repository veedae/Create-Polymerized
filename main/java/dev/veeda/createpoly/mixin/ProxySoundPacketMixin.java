package dev.veeda.createpoly.mixin;

import com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin({ClientboundSoundPacket.class, ClientboundSoundEntityPacket.class})
public abstract class ProxySoundPacketMixin {
    // Resolve per recipient during encoding. Never mutate the packet shared by a broadcast.
    @ModifyArg(
            method = "write",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/network/codec/StreamCodec;encode(Ljava/lang/Object;Ljava/lang/Object;)V",
                            ordinal = 0),
            index = 1)
    @SuppressWarnings("unchecked")
    private Object createpolySound(Object value) {
        return PolymerProxySounds.outgoing((Holder<SoundEvent>) value);
    }
}
