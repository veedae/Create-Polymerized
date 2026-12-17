package example;

import dev.veeda.createpoly.api.CreatePolymerApi;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.server.level.ServerPlayer;

/** Compile an external caller without importing any internal Create Polymerized classes. */
final class ExternalPatch {
    boolean nativeDuringPlay(ServerPlayer player) {
        return CreatePolymerApi.isNativeClient(player);
    }

    boolean nativeDuringEncoding(PacketContext recipient) {
        return CreatePolymerApi.isNativeClient(recipient);
    }
}
