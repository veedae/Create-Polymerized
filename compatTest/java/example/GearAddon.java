package example;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class GearAddon implements ModInitializer {
    public static final Identifier GEAR = Identifier.parse("example_gears:gear");

    @Override
    public void onInitialize() {
        var blockKey = ResourceKey.create(Registries.BLOCK, GEAR);
        var itemKey = ResourceKey.create(Registries.ITEM, GEAR);
        Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                new Block(BlockBehaviour.Properties.of().setId(blockKey)));
        Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey)));
    }
}
