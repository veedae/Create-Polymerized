package dev.veeda.createpoly.mixin;

import com.zurrtum.create.content.decoration.slidingDoor.SlidingDoorBlock;
import com.zurrtum.create.content.redstone.deskBell.DeskBellBlock;
import com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The server leaves these sounds to the game of whoever clicks, which does not play them without Create. */
public final class ProxyClickSoundMixin {
    @Mixin(DeskBellBlock.class)
    public abstract static class DeskBell {
        @ModifyArg(
                method = "useWithoutItem",
                at =
                        @At(
                                value = "INVOKE",
                                target =
                                        "Lcom/zurrtum/create/content/redstone/deskBell/DeskBellBlock;playSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;)V"))
        private Player ring(Player player) {
            return PolymerProxySounds.predicts(player) ? player : null;
        }
    }

    @Mixin(SlidingDoorBlock.class)
    public abstract static class SlidingDoor {
        @ModifyArg(
                method = {"useWithoutItem", "setOpen"},
                at =
                        @At(
                                value = "INVOKE",
                                target =
                                        "Lcom/zurrtum/create/content/decoration/slidingDoor/SlidingDoorBlock;playSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Z)V"))
        private Entity open(Entity opener) {
            return PolymerProxySounds.predicts(opener) ? opener : null;
        }
    }
}
