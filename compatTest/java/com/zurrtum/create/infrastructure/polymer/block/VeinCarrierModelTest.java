package com.zurrtum.create.infrastructure.polymer.block;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class VeinCarrierModelTest {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var definition = Blocks.SCULK_VEIN.getStateDefinition();
        try (var input = VeinCarrierModelTest.class.getResourceAsStream("/assets/minecraft/blockstates/sculk_vein.json")) {
            var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            var original = json.get("multipart").deepCopy();
            VeinCarrierModel.apply(json, "create:block/polymer/crack/test");
            if (!original.equals(json.get("multipart"))) throw new AssertionError("Vanilla geometry changed");
            var models = BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE, json)
                    .getOrThrow().instantiate(definition, () -> "sculk_vein");
            var base = Blocks.SCULK_VEIN.defaultBlockState();
            var proxy = models.get(base);
            var vanilla = models.get(base.setValue(BlockStateProperties.NORTH, true));
            if (models.size() != 128 || proxy == null || vanilla == null || proxy == vanilla)
                throw new AssertionError("Missing or shared carrier model");
            for (var state : definition.getPossibleStates()) {
                boolean faceless = state.setValue(BlockStateProperties.WATERLOGGED, false) == base;
                if (models.get(state) != (faceless ? proxy : vanilla)) throw new AssertionError(state);
            }
            System.out.println("PASS: two dedicated carrier states and 126 vanilla vein states");
        }
    }
}
