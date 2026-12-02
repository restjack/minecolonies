package com.minecolonies.core.colony.labour;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ItemAbilities;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Stripping a log the way an axe does: the axe's strip action (vanilla table plus NeoForge's strippables data map) says what the log at a position
 * becomes, so the species and the axis are the game's, not a name guess. Nothing here changes the world; the session sets the block and wears the axe.
 */
public final class LabourStrip
{
    private LabourStrip()
    {
    }

    /**
     * What the transformer makes of a block.
     *
     * @param state  the stripped state.
     * @param damage the wear one use costs the tool.
     */
    public record Result(BlockState state, int damage)
    {
    }

    /**
     * @return the standard axe (what planning assumes).
     */
    public static ItemStack standardAxe(final ServerLevel level)
    {
        return new ItemStack(Items.IRON_AXE);
    }

    /**
     * @return the tool if it can strip logs, or null (not an axe of this kind).
     */
    @Nullable
    public static ItemStack of(final ItemStack tool)
    {
        return tool.isEmpty() || !tool.canPerformAction(ItemAbilities.AXE_STRIP) ? null : tool;
    }

    /**
     * @param level the level.
     * @param pos   the block.
     * @param tool  the stripping tool.
     * @return what the tool turns the block into (a different block), or null.
     */
    @Nullable
    public static Result stripped(final ServerLevel level, final BlockPos pos, @Nullable final ItemStack tool)
    {
        if (tool == null || !level.isLoaded(pos))
        {
            return null;
        }
        final BlockState current = level.getBlockState(pos);
        final BlockState next = AxeItem.getAxeStrippingState(current);
        if (next != null && !next.isAir() && next.getBlock() != current.getBlock())
        {
            return new Result(next, 1);
        }
        return null;
    }
}
