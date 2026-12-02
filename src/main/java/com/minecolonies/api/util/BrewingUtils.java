package com.minecolonies.api.util;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * Brewing helpers. On MC 26.1.2 these go through {@code Level#potionBrewing()} (MC 26.3 replaced it with brewing recipes).
 */
public final class BrewingUtils
{
    private BrewingUtils()
    {
        // utility class
    }

    /**
     * @return true if the stack is a brewing reagent (the ingredient slot).
     */
    public static boolean isIngredient(@NotNull final Level level, @NotNull final ItemStack stack)
    {
        return level.potionBrewing().isIngredient(stack);
    }

    /**
     * @return true if the stack can go into a potion slot of the brewing stand.
     */
    public static boolean isInput(@NotNull final Level level, @NotNull final ItemStack stack)
    {
        return level.potionBrewing().isInput(stack);
    }

    /**
     * Brew the given potion with the given reagent.
     *
     * @return the brewed result, or {@code potion} itself when nothing matches.
     */
    public static ItemStack mix(@NotNull final Level level, @NotNull final ItemStack ingredient, @NotNull final ItemStack potion)
    {
        return level.potionBrewing().mix(ingredient, potion);
    }
}
