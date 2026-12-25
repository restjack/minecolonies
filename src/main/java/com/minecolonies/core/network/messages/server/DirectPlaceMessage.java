package com.minecolonies.core.network.messages.server;

import com.ldtteam.common.network.AbstractServerPlayMessage;
import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.structurize.storage.ServerFutureProcessor;
import com.ldtteam.structurize.storage.StructurePackMeta;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.blocks.interfaces.IRSComponentBlock;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.items.component.ColonyId;
import com.minecolonies.api.items.component.HutBlockData;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.SoundUtils;
import com.minecolonies.api.util.Utils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import com.ldtteam.structurize.api.compat.itemhandler.wrapper.InvWrapper;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.util.constant.TranslationConstants.WRONG_COLONY;

/**
 * Place a building directly without buildtool.
 */
public class DirectPlaceMessage extends AbstractServerPlayMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "direct_place", DirectPlaceMessage::new);

    /**
     * How far from the position a player may be: block interaction range plus a margin, the window stays open while he moves.
     */
    private static final double REACH_MARGIN = 4.0;

    /**
     * The state to be placed..
     */
    private final BlockState state;

    /**
     * The position to place it at.
     */
    private final BlockPos pos;

    /**
     * The stack which is going to be placed.
     */
    private final ItemStack stack;

    /**
     * The name of the structure pack the player selected, only known to the client.
     */
    private final String packName;

    /**
     * Place the building.
     *
     * @param state the state to be placed.
     * @param pos   the pos to place it at.
     * @param stack the stack in the hand.
     * @param packName the name of the selected structure pack.
     */
    public DirectPlaceMessage(final BlockState state, final BlockPos pos, final ItemStack stack, final String packName)
    {
        super(TYPE);
        this.state = state;
        this.pos = pos;
        this.stack = stack;
        this.packName = packName;
    }

    /**
     * Reads this packet from a {@link RegistryFriendlyByteBuf}.
     *
     * @param buf The buffer begin read from.
     */
    protected DirectPlaceMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        state = Block.stateById(buf.readInt());
        pos = buf.readBlockPos();
        stack = Utils.deserializeCodecMess(buf);
        packName = buf.readUtf();
    }

    /**
     * Writes this packet to a {@link RegistryFriendlyByteBuf}.
     *
     * @param buf The buffer being written to.
     */
    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        buf.writeInt(Block.getId(state));
        buf.writeBlockPos(pos);
        Utils.serializeCodecMess(buf, stack);
        buf.writeUtf(packName);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player)
    {
        final Level world = player.level();
        // The window is opened for a hut block in the player's hand, next to the block he clicked.
        if (!(state.getBlock() instanceof AbstractBlockHut) || state.getBlock() instanceof IRSComponentBlock
              || !(this.stack.getItem() instanceof final BlockItem blockItem) || blockItem.getBlock() != state.getBlock()
              || !player.isWithinBlockInteractionRange(pos, REACH_MARGIN)
              || !world.mayInteract(player, pos)
              || !world.getBlockState(pos).canBeReplaced())
        {
            SoundUtils.playErrorSound(player, player.blockPosition());
            return;
        }

        final int slot = InventoryUtils.findFirstSlotInItemHandlerWith(new InvWrapper(player.getInventory()), held -> ItemStack.isSameItemSameComponents(held, this.stack));
        if (slot == -1)
        {
            SoundUtils.playErrorSound(player, player.blockPosition());
            return;
        }

        final ItemStack stack = player.getInventory().getItem(slot).copyWithCount(1);
        final IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(world, pos);

        if ((colony == null && state.getBlock() == ModBlocks.blockHutTownHall) || (colony != null && colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS)))
        {
            final ColonyId colonyId = ColonyId.readFromItemStack(stack);
            if (colony != null && colonyId.hasColonyId() && colony.getID() != colonyId.id())
            {
                MessageUtils.format(WRONG_COLONY, colonyId.id()).sendTo(player);
                return;
            }

            // The colony's own pack when the server does not have the selected one.
            final StructurePackMeta selected = StructurePacks.hasPack(packName) ? StructurePacks.getStructurePack(packName) : null;
            final StructurePackMeta pack = selected != null || colony == null ? selected : StructurePacks.getStructurePack(colony.getStructurePack());
            if (pack == null)
            {
                SoundUtils.playErrorSound(player, player.blockPosition());
                return;
            }

            player.getInventory().removeItem(slot, 1);
            player.level().setBlockAndUpdate(pos, state);
            if (world.getBlockEntity(pos) instanceof final TileEntityColonyBuilding hut)
            {
                hut.setStructurePack(pack);

                ServerFutureProcessor.queueBlueprint(new ServerFutureProcessor.BlueprintProcessingData(StructurePacks.findBlueprintFuture(pack.getName(), blueprint -> blueprint.getBlockState(blueprint.getPrimaryBlockOffset()).getBlock() == state.getBlock()), world, (blueprint -> {
                    if (blueprint == null)
                    {
                        // The pack has no such hut: without a blueprint it can't become a building, so the player gets it back.
                        if (world.getBlockEntity(pos) == hut && world.removeBlock(pos, false) && !player.getInventory().add(stack))
                        {
                            player.drop(stack, false);
                        }
                        SoundUtils.playErrorSound(player, player.blockPosition());
                        return;
                    }
                    String fullPath = blueprint.getFilePath().toString();
                    fullPath = fullPath.replace(pack.getPath().toString() + "/", "");
                    hut.setBlueprintPath(fullPath + "/" + blueprint.getFileName().substring(0, blueprint.getFileName().length() - 1) + "1.blueprint");
                    state.getBlock().setPlacedBy(world, pos, state, player, stack);

                    final HutBlockData hutComponent = HutBlockData.readFromItemStack(stack);
                    if (hutComponent != null && colony != null)
                    {
                        final IBuilding building = colony.getServerBuildingManager().getBuilding(pos);
                        if (building != null)
                        {
                            building.setBuildingLevel(hutComponent.level());
                            building.setDeconstructed();
                        }
                    }
                })));
            }
        }
    }
}
