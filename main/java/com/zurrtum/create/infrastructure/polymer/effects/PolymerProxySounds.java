package com.zurrtum.create.infrastructure.polymer.effects;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.zurrtum.create.foundation.block.SoundControlBlock;
import com.zurrtum.create.infrastructure.polymer.PolymerBedrockCarriers;
import com.zurrtum.create.infrastructure.polymer.nativeclient.PolymerNativeClients;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import eu.pb4.polymer.resourcepack.api.ResourcePackBuilder;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

public final class PolymerProxySounds {
    private PolymerProxySounds() {}

    // The pack aliases are the source of truth for the vanilla events that need server playback.
    private static final Set<String> REDIRECTED = readAliases();

    private static Set<String> readAliases() {
        try (var stream = PolymerProxySounds.class.getResourceAsStream("/assets/createpoly/sounds.json")) {
            if (stream == null) throw new IllegalStateException("Missing proxy sound aliases");
            return Set.copyOf(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject()
                    .keySet());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load proxy sound aliases", e);
        }
    }

    public static boolean create(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("create");
    }

    static boolean redirected(Identifier id) {
        return id.getNamespace().equals("minecraft") && REDIRECTED.contains(id.getPath());
    }

    static JsonObject silence(String existing) {
        JsonObject sounds = existing == null
                ? new JsonObject()
                : JsonParser.parseString(existing).getAsJsonObject();
        for (String key : REDIRECTED) {
            JsonObject entry = new JsonObject();
            entry.addProperty("replace", true);
            entry.add("sounds", new JsonArray());
            sounds.add(key, entry);
        }
        return sounds;
    }

    public static void addAssets(ResourcePackBuilder builder) {
        String path = "assets/minecraft/sounds.json";
        builder.addStringData(path, silence(builder.getStringData(path)).toString());
    }

    public static boolean active(ServerPlayer player) {
        // Geyser answers for its players that a required pack is loaded, but they never see it.
        return !PolymerNativeClients.isNative(player)
                && !PolymerBedrockCarriers.isBedrock(player.getUUID())
                && PolymerResourcePackUtils.hasMainPack(player.connection);
    }

    /** Whether this is somebody whose own game plays the sounds of what they do with Create's blocks. */
    public static boolean predicts(Entity actor) {
        return !(actor instanceof ServerPlayer player) || PolymerNativeClients.isNative(player);
    }

    public static Holder<SoundEvent> outgoing(Holder<SoundEvent> sound) {
        var event = sound.value();
        if (!redirected(event.location())) return sound;
        PacketContext context = PacketContext.get();
        if (context == null
                || PolymerNativeClients.isNative(context)
                || PolymerBedrockCarriers.isBedrock(context)
                || !PolymerResourcePackUtils.hasMainPack(context)) return sound;
        return alias(sound);
    }

    static Holder<SoundEvent> alias(Holder<SoundEvent> sound) {
        var event = sound.value();
        return Holder.direct(new SoundEvent(
                Identifier.fromNamespaceAndPath("createpoly", event.location().getPath()), event.fixedRange()));
    }

    public static void step(ServerPlayer player, BlockPos pos, BlockState state) {
        step(player, state, type(player, pos, state), false);
    }

    public static void step(ServerPlayer player, BlockState state, boolean muffled) {
        step(player, state, state.getSoundType(), muffled);
    }

    private static void step(ServerPlayer player, BlockState state, SoundType type, boolean muffled) {
        var sound = type.getStepSound();
        if (!create(state) && !redirected(sound.location())) return;
        if (player.isSilent() || !active(player)) return;
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(sound),
                player.getSoundSource(),
                player.getX(),
                player.getY(),
                player.getZ(),
                type.getVolume() * (muffled ? .05f : .15f),
                type.getPitch() * (muffled ? .8f : 1f),
                java.util.concurrent.ThreadLocalRandom.current().nextLong()));
    }

    public static void land(ServerPlayer player, BlockState state, SoundType type) {
        var sound = type.getFallSound();
        if (!create(state) && !redirected(sound.location())) return;
        if (!active(player) || player.isSilent()) return;
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(sound),
                player.getSoundSource(),
                player.getX(),
                player.getY(),
                player.getZ(),
                type.getVolume() * .5f,
                type.getPitch() * .75f,
                java.util.concurrent.ThreadLocalRandom.current().nextLong()));
    }

    /** Whether the game breaks a block with this event. Only one of the two has a sound. */
    public static boolean breaks(int event) {
        return event == LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK || event == LevelEvent.PARTICLES_DESTROY_BLOCK;
    }

    /** Whoever breaks a block is not sent the event that everybody else is. */
    public static void breaker(ServerPlayer player, int event, BlockPos pos, BlockState source, BlockState material) {
        boolean creative = player.getAbilities().instabuild;
        boolean packed = active(player);
        if (event == LevelEvent.PARTICLES_DESTROY_BLOCK) {
            if (create(source))
                player.connection.send(new ClientboundLevelEventPacket(event, pos, Block.getId(material), false));
        } else if (create(source)) {
            // Without the pack a client plays the sound of the stand-in it sees, but only in creative.
            if (packed || !creative && !PolymerBedrockCarriers.isBedrock(player.getUUID()))
                breakSound(player, pos, material);
            // In survival Polymer sends the particles.
            if (packed && creative) specks(player, pos, material);
        } else if (packed && redirected(source.getSoundType().getBreakSound().location())) {
            // The breaking player already predicted the particles.
            breakSound(player, pos, source);
        }
    }

    /** The sound of a hit, if the player's own client does not play the right one. */
    public static boolean mine(ServerPlayer player, BlockPos pos, BlockState state) {
        if (state.isAir() || !active(player)) return false;
        var type = type(player, pos, state);
        if (!create(state) && !redirected(type.getHitSound().location())) return false;
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(type.getHitSound()),
                SoundSource.BLOCKS,
                pos.getX() + .5,
                pos.getY() + .5,
                pos.getZ() + .5,
                (type.getVolume() + 1) / 8f,
                type.getPitch() * .5f,
                java.util.concurrent.ThreadLocalRandom.current().nextLong()));
        return true;
    }

    /** As in Create's client, a copycat sounds like the material in it. */
    private static SoundType type(ServerPlayer player, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof SoundControlBlock block
                ? block.getSoundGroup(player.level(), pos)
                : state.getSoundType();
    }

    private static void breakSound(ServerPlayer player, BlockPos pos, BlockState state) {
        var type = state.getSoundType();
        player.connection.send(new ClientboundSoundPacket(
                Holder.direct(type.getBreakSound()),
                SoundSource.BLOCKS,
                pos.getX() + .5,
                pos.getY() + .5,
                pos.getZ() + .5,
                (type.getVolume() + 1) * .5f,
                type.getPitch() * .8f,
                java.util.concurrent.ThreadLocalRandom.current().nextLong()));
    }

    /** Sends the sound of a hit or break apart from its particles. False if the event can go out as it is. */
    public static boolean replaceEvent(ServerPlayer player, ClientboundLevelEventPacket packet) {
        int event = packet.getType();
        var pos = packet.getPos();
        if (event == LevelEvent.PARTICLES_AND_SOUND_DESTROY_PROGRESS) {
            if (!mine(player, pos, player.level().getBlockState(pos))) return false;
            player.connection.send(new ClientboundLevelEventPacket(
                    LevelEvent.PARTICLES_DESTROY_PROGRESS, pos, packet.getData(), packet.isGlobalEvent()));
            return true;
        }
        if (!breaks(event) || !active(player)) return false;
        var state = Block.stateById(packet.getData());
        boolean create = create(state);
        if (create) state = PolymerBlockParticles.material(player.level(), pos, state);
        if (event == LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK
                && (create || redirected(state.getSoundType().getBreakSound().location())))
            breakSound(player, pos, state);
        if (create) specks(player, pos, state);
        return create;
    }

    private static void specks(ServerPlayer player, BlockPos pos, BlockState state) {
        var texture = PolymerBlockParticles.get(state);
        if (texture == null) texture = create(state) ? Blocks.ANDESITE.defaultBlockState() : state;
        player.connection.send(new ClientboundLevelParticlesPacket(
                new BlockParticleOption(ParticleTypes.BLOCK, texture),
                false,
                false,
                pos.getX() + .5,
                pos.getY() + .5,
                pos.getZ() + .5,
                .16f,
                .16f,
                .16f,
                .08f,
                16));
    }
}
