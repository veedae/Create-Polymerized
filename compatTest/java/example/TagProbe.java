package example;

import com.mojang.authlib.GameProfile;
import eu.pb4.polymer.common.api.PolymerCommonUtils;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import net.minecraft.core.Holder;
import net.minecraft.network.Connection;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundSource;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeClients;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeRegistryIds;
import dev.veeda.createpoly.api.CreatePolymerApi;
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
                var packKeys = checkSoundPack();
                var profile = new GameProfile(UUID.randomUUID(), "CompatProbe");
                check(server, profile, false, packKeys);
                check(server, profile, true, packKeys);
                check(server, profile, false, packKeys);
                System.out.println("PASS: projected gear for vanilla, native Create and vanilla reconnect");
            } catch (Throwable failure) {
                System.err.println("FAIL: compatibility probe");
                failure.printStackTrace();
            } finally {
                server.halt(false);
            }
        });
    }

    private static void check(MinecraftServer server, GameProfile profile, boolean nativeCreate, java.util.Set<String> packKeys) {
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
            checkEffects(server, profile, nativeCreate);
            PacketContext.runWithContext(context, () -> {
                if (!nativeCreate) {
                    var mapper = BlockMapper.getDefault(context);
                    var predicted = new TreeSet<String>();
                    for (var b : blocks) {
                        if (!blocks.getKey(b).getNamespace().equals("create")) continue;
                        for (var state : b.getStateDefinition().getPossibleStates()) {
                            var type = mapper.toClientSideState(state, context).getSoundType();
                            for (var sound : List.of(type.getBreakSound(), type.getHitSound(), type.getStepSound(), type.getFallSound()))
                                if (!sound.location().toString().equals("minecraft:intentionally_empty"))
                                    predicted.add(sound.location().getPath());
                        }
                    }
                    if (!predicted.equals(packKeys)) throw new AssertionError("Proxy sounds " + predicted + " vs pack " + packKeys);
                }
                checkSound(server, context, nativeCreate);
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
                        var tags = ClientboundUpdateTagsPacket.STREAM_CODEC.decode(buf).tags();
                        // Pinned client snapshot IDs for stick, cogwheel and stone, independent of server order.
                        var expected = nativeCreate ? IntList.of(1060, 1658) : IntList.of(1060);
                        if (!expected.equals(tags.get(Registries.ITEM).tags().get(TAG))
                                || !IntList.of(1).equals(tags.get(Registries.BLOCK).tags().get(TAG)))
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

    private static java.util.Set<String> checkSoundPack() throws Exception {
        var keys = new TreeSet<String>();
        var creator = eu.pb4.polymer.resourcepack.api.ResourcePackCreator.create();
        creator.creationEvent.register(builder -> builder.addStringData("assets/minecraft/sounds.json",
                "{\"other.event\":{\"sounds\":[\"other:sample\"]}}"));
        creator.afterInitialCreationEvent.register(dev.veeda.createpoly.PatchAssets::addOverrides);
        var output = java.nio.file.Path.of("polymer", "sound-probe.zip");
        creator.build(output);
        try (var zip = new java.util.zip.ZipFile(output.toFile())) {
            var vanilla = readSounds(zip, "minecraft");
            var aliases = readSounds(zip, "createpoly");
            if (zip.getEntry("assets/createpoly/train_hat_profiles.json") != null)
                throw new AssertionError("Server-only assets leaked into pack");
            if (!vanilla.getAsJsonObject("other.event").getAsJsonArray("sounds").get(0).getAsString().equals("other:sample"))
                throw new AssertionError("Existing pack sound lost");
            keys.addAll(aliases.keySet());
            if (!keys.containsAll(List.of("block.snow.step", "block.sculk_vein.break"))) throw new AssertionError(keys);
            for (String key : keys) {
                var entry = vanilla.getAsJsonObject(key);
                if (!entry.get("replace").getAsBoolean() || !entry.getAsJsonArray("sounds").isEmpty())
                    throw new AssertionError("Client prediction still enabled for " + key);
                int count = aliases.getAsJsonObject(key).getAsJsonArray("sounds").size();
                if (count == 0 || key.equals("block.snow.step") && count != 4 || key.equals("block.sculk_vein.break") && count != 5)
                    throw new AssertionError("Missing vanilla sound references for " + key);
            }
        }
        System.out.println("PASS: sound aliases, prediction overrides and unrelated pack entries");
        return keys;
    }

    private static com.google.gson.JsonObject readSounds(java.util.zip.ZipFile zip, String namespace) throws Exception {
        try (var stream = zip.getInputStream(zip.getEntry("assets/" + namespace + "/sounds.json"))) {
            return com.google.gson.JsonParser.parseString(new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static final class Capture extends Connection {
        final List<Packet<?>> packets = new ArrayList<>();
        Capture() { super(PacketFlow.SERVERBOUND); }
        @Override
        public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
            packets.add(packet);
        }
    }

    private static final class Walker extends ServerPlayer {
        Walker(MinecraftServer server, GameProfile profile) {
            super(server, server.overworld(), profile, ClientInformation.createDefault());
        }
        void stepOn(BlockState state) { playStepSound(blockPosition(), state); }
    }

    private static void checkEffects(MinecraftServer server, GameProfile profile, boolean nativeCreate) {
        var capture = new Capture();
        var player = new Walker(server, profile);
        var listener = new ServerGamePacketListenerImpl(server, capture, player, CommonListenerCookie.createInitial(profile, false));
        var shaft = BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:shaft")).defaultBlockState();
        var cogwheel = BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:cogwheel")).defaultBlockState();
        var track = BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:track")).defaultBlockState();
        if (shaft.isAir() || track.isAir()) throw new AssertionError("Missing Create fixtures");
        for (boolean loaded : new boolean[] {false, true, false}) {
            PolymerCommonUtils.setHasResourcePack(listener.getPacketContext(), PolymerResourcePackUtils.getMainUuid(), loaded);
            boolean active = loaded && !nativeCreate;
            for (var block : List.of(cogwheel.getBlock(), Blocks.STONE)) {
                boolean include = eu.pb4.polymer.core.api.block.PolymerBlockUtils.isIgnoringPlaySoundExceptedEntity(
                        player, block.asItem().getDefaultInstance(), net.minecraft.world.InteractionHand.MAIN_HAND,
                        Blocks.STONE.defaultBlockState(), new net.minecraft.world.phys.BlockHitResult(
                                net.minecraft.world.phys.Vec3.ZERO, net.minecraft.core.Direction.UP, net.minecraft.core.BlockPos.ZERO, false),
                        player.level());
                if (include != (active && block == cogwheel.getBlock())) throw new AssertionError("Placement " + block + " " + include);
            }
            for (var state : List.of(track, cogwheel, Blocks.SNOW.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState())) {
                capture.packets.clear();
                var type = state.getSoundType();
                com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds.mine(player, player.blockPosition(), state);
                com.zurrtum.create.infrastructure.polymer.effects.PolymerProxySounds.land(player, state, type);
                var events = capture.packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                        .map(packet -> ((ClientboundSoundPacket) packet).getSound().value().location()).toList();
                if (!events.equals(active && !state.is(Blocks.DEEPSLATE)
                        ? List.of(type.getHitSound().location(), type.getFallSound().location()) : List.of()))
                    throw new AssertionError("Mining and landing " + state + " " + events);
                capture.packets.clear();
                player.stepOn(state);
                var sounds = capture.packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                        .map(ClientboundSoundPacket.class::cast).toList();
                int count = active && !state.is(Blocks.DEEPSLATE) ? 1 : 0;
                if (sounds.size() != count || count == 1 && !sounds.getFirst().getSound().value().location()
                        .equals(state.getSoundType().getStepSound().location()))
                    throw new AssertionError("Step " + state + " active=" + active + " " + sounds);
            }
            for (var state : List.of(shaft, cogwheel, Blocks.SCULK_VEIN.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState())) {
                for (int event : new int[] {LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK, LevelEvent.PARTICLES_DESTROY_BLOCK}) {
                    capture.packets.clear();
                    listener.send(new ClientboundLevelEventPacket(event,
                            player.blockPosition(), Block.getId(state), false));
                    var sounds = capture.packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                            .map(ClientboundSoundPacket.class::cast).toList();
                    int count = active && event == LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK && !state.is(Blocks.DEEPSLATE) ? 1 : 0;
                    if (sounds.size() != count || count == 1 && !sounds.getFirst().getSound().value().location()
                            .equals(state.getSoundType().getBreakSound().location()))
                        throw new AssertionError("Break " + event + " " + state + " active=" + active + " " + capture.packets);
                    boolean split = active && (state == shaft || state == cogwheel);
                    if (capture.packets.stream().filter(ClientboundLevelParticlesPacket.class::isInstance).count() != (split ? 1 : 0)
                            || capture.packets.stream().filter(ClientboundLevelEventPacket.class::isInstance).count() != (split ? 0 : 1))
                        throw new AssertionError("Wrong particles " + capture.packets);
                }
            }
        }
        System.out.println("PASS: track, snow, shaft, vein and stone effects, native=" + nativeCreate);
    }

    private static void checkSound(MinecraftServer server, Recipient context, boolean nativeCreate) {
        for (var sound : List.of(Blocks.SNOW.defaultBlockState().getSoundType().getStepSound(),
                Blocks.SCULK_VEIN.defaultBlockState().getSoundType().getBreakSound(),
                Blocks.STONE.defaultBlockState().getSoundType().getBreakSound(),
                Blocks.DEEPSLATE.defaultBlockState().getSoundType().getBreakSound())) {
            var packet = new ClientboundSoundPacket(Holder.direct(sound), SoundSource.BLOCKS, 1, 2, 3, .5f, .8f, 42L);
            for (boolean loaded : new boolean[] {false, true, false}) {
                PolymerCommonUtils.setHasResourcePack((PacketContext) context, PolymerResourcePackUtils.getMainUuid(), loaded);
                var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
                try {
                    ClientboundSoundPacket.STREAM_CODEC.encode(buf, packet);
                    var result = ClientboundSoundPacket.STREAM_CODEC.decode(buf);
                    var expected = loaded && !nativeCreate && !sound.location().getPath().equals("block.deepslate.break")
                            ? Identifier.fromNamespaceAndPath("createpoly", sound.location().getPath()) : sound.location();
                    if (!expected.equals(result.getSound().value().location()) || packet.getSound().value() != sound
                            || result.getVolume() != .5f || result.getPitch() != .8f || result.getSeed() != 42L)
                        throw new AssertionError("Sound " + sound + " native=" + nativeCreate + " loaded=" + loaded
                                + " expected=" + expected + " actual=" + result.getSound().value().location());
                } finally {
                    buf.release();
                }
            }
        }
        System.out.println("PASS: sound packets before pack, loaded and unloaded, native=" + nativeCreate);
    }

    private static final class Recipient implements PacketContext, PacketContextProvider {
        private final Map<ReadKey<?>, Object> values = new IdentityHashMap<>();
        Recipient(GameProfile profile, MinecraftServer server) {
            values.put(CONNECTION, new Connection(PacketFlow.SERVERBOUND));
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
