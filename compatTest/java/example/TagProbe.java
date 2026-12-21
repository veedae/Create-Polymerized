package example;

import com.mojang.authlib.GameProfile;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeClients;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeRegistryIds;
import dev.veeda.createpoly.api.CreatePolymerApi;
import dev.veeda.createpoly.mixin.NativeTagPayloadAccessor;
import eu.pb4.polymer.blocks.api.BlockModelType;
import eu.pb4.polymer.blocks.api.PolymerBlockModel;
import eu.pb4.polymer.blocks.api.PolymerBlockResourceUtils;
import eu.pb4.polymer.core.api.block.BlockMapper;
import eu.pb4.polymer.core.api.item.PolymerItem;
import eu.pb4.polymer.core.api.utils.PolymerSyncedObject;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.tags.TagNetworkSerialization.NetworkPayload;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Test server only. Simulate negotiated recipients, encode the same packet, then stop. */
public final class TagProbe implements ModInitializer {
    private static final Identifier TAG = Identifier.parse("example_gears:mixed");

    @Override
    public void onInitialize() {
        var model = PolymerBlockModel.of(Identifier.parse("minecraft:block/glass"));
        for (var pool : List.of(BlockModelType.LEAVES, BlockModelType.LEAVES_WATERLOGGED,
                BlockModelType.BIOME_COLORED_LEAVES, BlockModelType.BIOME_COLORED_LEAVES_WATERLOGGED)) {
            int left = PolymerBlockResourceUtils.getBlocksLeft(pool);
            var state = PolymerBlockResourceUtils.requestBlock(pool, model);
            if (state == null || PolymerBlockResourceUtils.getBlocksLeft(pool) != left - 1
                    || state.getFluidState().isEmpty() == pool.name().endsWith("_WATERLOGGED"))
                throw new AssertionError("Addon could not allocate " + pool + " with " + left + " left");
            System.out.println("PASS: addon allocated " + pool + " from " + left + " remaining states");
        }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                var profile = new GameProfile(UUID.randomUUID(), "CompatProbe");
                check(server, profile, false);
                check(server, profile, true);
                check(server, profile, false);
                System.out.println("PASS: projected gear for vanilla, native Create and vanilla reconnect");
            } catch (Throwable failure) {
                System.err.println("FAIL: compatibility probe");
                failure.printStackTrace();
            } finally {
                server.halt(false);
            }
        });
    }

    private static void check(MinecraftServer server, GameProfile profile, boolean nativeCreate) {
        var items = BuiltInRegistries.ITEM;
        var blocks = BuiltInRegistries.BLOCK;
        var gear = items.getValue(GearAddon.GEAR);
        var block = blocks.getValue(GearAddon.GEAR);
        var cog = items.getValue(Identifier.parse("create:cogwheel"));
        var itemTag = new NetworkPayload(Map.of(TAG, IntList.of(items.getId(gear), items.getId(Items.STICK), items.getId(cog))));
        var blockTag = new NetworkPayload(Map.of(TAG, IntList.of(blocks.getId(block), blocks.getId(Blocks.STONE))));
        var packet = new ClientboundUpdateTagsPacket(Map.of(Registries.ITEM, itemTag, Registries.BLOCK, blockTag));
        PolymerNativeClients.onKnownPacks(profile, nativeCreate
                ? List.of(new KnownPack("vanilla", "create", "6.0.9-3")) : List.of());
        var context = new Recipient(profile, server);
        try {
            PacketContext.runWithContext(context, () -> {
                if (CreatePolymerApi.isNativeClient(context) != nativeCreate) throw new AssertionError("Detection");
                var overlay = (PolymerItem) PolymerSyncedObject.getSyncedObject(items, gear);
                if (overlay.getPolymerItem(gear.getDefaultInstance(), context) != (nativeCreate ? cog : Items.IRON_NUGGET))
                    throw new AssertionError("Item projection");
                if (!BlockMapper.getDefault(context).toClientSideState(block.defaultBlockState(), context).is(Blocks.IRON_BLOCK))
                    throw new AssertionError("Block projection");
                var buf = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    PolymerNativeRegistryIds.enterCodec();
                    try {
                        ClientboundUpdateTagsPacket.STREAM_CODEC.encode(buf, packet);
                    } finally {
                        PolymerNativeRegistryIds.exitCodec();
                    }
                    PacketContext.runWithoutContext(() -> {
                        var tags = ClientboundUpdateTagsPacket.STREAM_CODEC.decode(buf).getTags();
                        // Pinned client snapshot IDs for stick, cogwheel and stone, independent of server order.
                        var expected = nativeCreate ? IntList.of(974, 1537) : IntList.of(974);
                        if (!expected.equals(((NativeTagPayloadAccessor) (Object) tags.get(Registries.ITEM)).nativeTags().get(TAG))
                                || !IntList.of(1).equals(((NativeTagPayloadAccessor) (Object) tags.get(Registries.BLOCK)).nativeTags().get(TAG)))
                            throw new AssertionError("Unexpected tags " + tags);
                    });
                } finally {
                    buf.release();
                }
            });
        } finally {
            PolymerNativeClients.forget(profile.id());
        }
    }

    private static final class Recipient implements PacketContext, PacketContextProvider {
        private final Map<ReadKey<?>, Object> values = new IdentityHashMap<>();
        Recipient(GameProfile profile, MinecraftServer server) {
            values.put(GAME_PROFILE, profile);
            values.put(SERVER_INSTANCE, server);
            values.put(REGISTRY_ACCESS, server.registryAccess());
        }
        public PacketContext getPacketContext() { return this; }
        @SuppressWarnings("unchecked")
        public <T> T get(ReadKey<T> key) { return (T) values.get(key); }
        public <T> void set(Key<T> key, T value) { values.put(key, value); }
    }
}
