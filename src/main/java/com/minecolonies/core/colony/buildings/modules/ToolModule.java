package com.minecolonies.core.colony.buildings.modules;

import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import net.minecraft.world.item.Item;

/**
 * Server side of the tool window: the tool the building hands out to a player.
 */
public class ToolModule extends AbstractBuildingModule
{
    /**
     * The worker specific tool.
     */
    private final Item tool;

    /**
     * The tool of the worker.
     * @param tool the item.
     */
    public ToolModule(final Item tool)
    {
        this.tool = tool;
    }

    /**
     * Get the correct tool.
     * @return the tool to give.
     */
    public Item getTool()
    {
        return tool;
    }
}
