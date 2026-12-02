package com.minecolonies.core.generation.defaults;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.items.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.datamaps.builtin.Compostable;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.DataMapProvider;
import org.jetbrains.annotations.NotNull;
import java.util.concurrent.CompletableFuture;
/**
 * Datagen for data maps.
 */
public class DefaultDataMapsProvider extends DataMapProvider
{
    public DefaultDataMapsProvider(@NotNull final PackOutput packOutput,
                                   @NotNull final CompletableFuture<HolderLookup.Provider> lookupProvider)
    {
        super(packOutput, lookupProvider);
    }
    @Override
    protected void gather(@NotNull final HolderLookup.Provider provider)
    {
        bindDefaultComponentsForDatagen(provider);
        generateCompostables();
    }

    /**
     * Port 26.1.2: NeoForge 26.1.2 still has the compostables data map (26.3 dropped it), so this is 1.21's datagen again.
     */
    private void generateCompostables()
    {
        final Builder<Compostable, Item> builder = builder(NeoForgeDataMaps.COMPOSTABLES);

        // these items aren't registered in "getAllFoods"
        registerCompostItemFromNutrition(builder, ModItems.milkyBread.asItem(), 6f);
        registerCompostItemFromNutrition(builder, ModItems.sugaryBread.asItem(), 6f);
        registerCompostItemFromNutrition(builder, ModItems.goldenBread.asItem(), 6f);
        registerCompostItemFromNutrition(builder, ModItems.chorusBread.asItem(), 6f);

        for (final Item item : ModItems.getAllIngredients())
        {
            registerCompostItemFromNutrition(builder, item, 10f);
        }
        for (final Item item : ModItems.getAllFoods())
        {
            registerCompostItemFromNutrition(builder, item, 6f);
        }

        builder.add(ModItems.mistletoe.builtInRegistryHolder(), new Compostable(0.5f), false);

        for (final Block block : ModBlocks.getCrops())
        {
            builder.add(block.asItem().builtInRegistryHolder(), new Compostable(0.5f), false);
        }
        builder.add(ModBlocks.blockCompostedDirt.asItem().builtInRegistryHolder(), new Compostable(1.0f), false);
    }

    private static void registerCompostItemFromNutrition(final Builder<Compostable, Item> builder, final Item item, final float factor)
    {
        final FoodProperties food = new ItemStack(item).get(DataComponents.FOOD);
        if (food != null)
        {
            final float strength = Math.min(1.0f, food.nutrition() / factor);
            if (strength > 0)
            {
                builder.add(item.builtInRegistryHolder(), new Compostable(strength), false);
            }
        }
    }

    /**
     * Since 26.2 ItemStacks need their item's default components bound, and datagen never runs the server reload
     * that binds them. Bind the real vanilla/mod defaults (the same snapshot the reload and FMLEventHandler apply):
     * the crafting/loot providers that run after this one rely on them, e.g. enchanting an enchanted book needs its
     * default stored_enchantments, and ItemNbtCalculator derives the item matching keys from each item's defaults.
     * Binding empty maps here instead silently produced blank Enchanter books and a gutted matching table.
     * <p>
     * NeoForge's dev-only component check (CommonHooks.validateComponent, active when IS_RUNNING_IN_IDE) rejects
     * vanilla's own banner-pattern items here: in datagen their provides_banner_patterns tag resolves to the
     * lookup's unbound placeholder HolderSet, an identity-compared singleton that is not a record. That is a
     * datagen artefact, not a bad component, so the check is paused for this one bind.
     */
    private static void bindDefaultComponentsForDatagen(@NotNull final HolderLookup.Provider provider)
    {
        final boolean inIde = SharedConstants.IS_RUNNING_IN_IDE;
        SharedConstants.IS_RUNNING_IN_IDE = false;
        try
        {
            BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(provider).forEach(DataComponentInitializers.PendingComponents::apply);
        }
        finally
        {
            SharedConstants.IS_RUNNING_IN_IDE = inIde;
        }
    }
}
