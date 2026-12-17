package dev.veeda.createpoly.api;

import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeClients;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.server.level.ServerPlayer;

/** Server-side queries for external Polymer patches. Native Create says nothing about installed addons. */
public final class CreatePolymerApi {
    private CreatePolymerApi() {}

    /** True after this player has negotiated the pinned Create Fly version. */
    public static boolean isNativeClient(ServerPlayer player) {
        return PolymerNativeClients.isNative(player);
    }

    /** Use the recipient context during packet encoding. Missing profiles return false. */
    public static boolean isNativeClient(PacketContext context) {
        return PolymerNativeClients.isNative(context);
    }
}
