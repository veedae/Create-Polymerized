package example;

import dev.veeda.createpoly.api.CreatePolymerApi;
import eu.pb4.polymer.core.api.block.PolymerBlock;
import eu.pb4.polymer.core.api.item.PolymerItem;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Server-only patch. Both recipients lack the addon, even when they have Create. */
public final class GearPatch implements ModInitializer {
    @Override
    public void onInitialize() {
        var gear = Identifier.parse("example_gears:gear");
        var cogwheel = BuiltInRegistries.ITEM.getValue(Identifier.parse("create:cogwheel"));
        PolymerItem.registerOverlay(BuiltInRegistries.ITEM.getValue(gear),
                (stack, context) -> CreatePolymerApi.isNativeClient(context) ? cogwheel : Items.IRON_NUGGET);
        PolymerBlock.registerOverlay(BuiltInRegistries.BLOCK.getValue(gear),
                (state, context) -> Blocks.IRON_BLOCK.defaultBlockState());
    }
}
