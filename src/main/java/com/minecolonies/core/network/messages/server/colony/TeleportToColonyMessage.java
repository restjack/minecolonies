package com.minecolonies.core.network.messages.server.colony;

import com.ldtteam.common.network.PlayMessageType;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.connections.ColonyConnection;
import com.minecolonies.api.colony.connections.DiplomacyStatus;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.MathUtils;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingGateHouse;
import com.minecolonies.core.network.messages.server.AbstractColonyServerMessage;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import com.minecolonies.core.util.TeleportHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import com.ldtteam.structurize.api.compat.itemhandler.wrapper.InvWrapper;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

import static com.minecolonies.api.util.constant.Constants.STACKSIZE;
import static com.minecolonies.api.util.constant.SchematicTagConstants.TAG_GATE;
import static com.minecolonies.api.util.constant.TranslationConstants.COM_MINECOLONIES_CONNECTION_FAIL;

/**
 * Message for trying to teleport to a friends colony.
 */
public class TeleportToColonyMessage extends AbstractColonyServerMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "teleport_to_colony", TeleportToColonyMessage::new);

    /**
     * How many blocks a gold nugget pays for.
     */
    public static final int BLOCKS_PER_NUGGET = 125;

    /**
     * Origin colony id.
     */
    private int originColonyId;

    /**
     * Gatehouse pos to teleport to.
     */
    private BlockPos pos;

    public TeleportToColonyMessage(final ResourceKey<Level> dimensionId, final int colonyId, final BlockPos pos, final int originColonyId)
    {
        super(TYPE, dimensionId, colonyId);
        this.pos = pos;
        this.originColonyId = originColonyId;
    }

    protected TeleportToColonyMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        this.pos = buf.readBlockPos();
        this.originColonyId = buf.readInt();
    }

    @Nullable
    @Override
    protected Action permissionNeeded()
    {
        return null;
    }

    @Override
    protected void toBytes(final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        buf.writeBlockPos(pos);
        buf.writeInt(originColonyId);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony)
    {
        if (player == null)
        {
            return;
        }

        final IColony originColony = IColonyManager.getInstance().getColonyByDimension(originColonyId, player.level().dimension());
        if (originColony == null)
        {
            return;
        }

        if (originColony.getConnectionManager().getColonyDiplomacyStatus(colony.getID()) != DiplomacyStatus.ALLIES)
        {
            return;
        }

        if (originColony.getPermissions().hasPermission(player, Action.TELEPORT_TO_COLONY) || colony.getPermissions().hasPermission(player, Action.TELEPORT_TO_COLONY))
        {
            final TileEntityColonyBuilding gateHouse = findGateHouse(originColony, colony);
            if (gateHouse == null)
            {
                MessageUtils.format(COM_MINECOLONIES_CONNECTION_FAIL).sendTo(player);
                return;
            }

            // What the travel window shows: members of the colony travel free, everybody else pays for the distance from the gatehouse he stands at.
            int cost = 0;
            if (!originColony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
            {
                final BlockPos originGate = originColony.getServerBuildingManager().getBuildings().values().stream()
                    .filter(building -> building instanceof BuildingGateHouse)
                    .map(IBuilding::getPosition)
                    .min(Comparator.comparingDouble(gate -> gate.distSqr(player.blockPosition())))
                    .orElse(null);
                if (originGate == null)
                {
                    return;
                }
                cost = (int) BlockPosUtil.dist(pos, originGate) / BLOCKS_PER_NUGGET;
            }

            if (cost > 0)
            {
                if (!InventoryUtils.attemptReduceStackInItemHandler(new InvWrapper(player.getInventory()), new ItemStack(Items.GOLD_NUGGET), cost))
                {
                    MessageUtils.format("com.ldtteam.gatehouse.travel.cost").sendTo(player);
                    return;
                }

                int output = cost/2;
                if (output <= STACKSIZE)
                {
                    InventoryUtils.addItemStackToItemHandler(gateHouse.getInventory(), new ItemStack(Items.GOLD_NUGGET, output));
                }
                else
                {
                    for (int i = 0; i < output/STACKSIZE; i++)
                    {
                        if (output > 0)
                        {
                            final int qty = Math.min(STACKSIZE, output);
                            InventoryUtils.addItemStackToItemHandler(gateHouse.getInventory(), new ItemStack(Items.GOLD_NUGGET, qty));
                            output -= qty;
                        }
                    }
                }
            }

            final List<BlockPos> posList = gateHouse.getCachedWorldTagNamePosMap().get(TAG_GATE);
            if (posList == null || posList.isEmpty())
            {
                TeleportHelper.colonyTeleport(player, colony, gateHouse.getBlockPos());
            }
            else
            {
                TeleportHelper.colonyTeleport(player, colony, posList.get(MathUtils.RANDOM.nextInt(posList.size())));
            }
        }
    }

    /**
     * The gatehouse of the target colony to travel to. The window of the origin colony lists an ally of an ally with the position of the gatehouse in between,
     * so for those any gatehouse of the target colony is taken.
     *
     * @param originColony the colony the player starts from.
     * @param colony       the colony he travels to.
     * @return the gatehouse, or null if the message names no gatehouse of that colony.
     */
    @Nullable
    private TileEntityColonyBuilding findGateHouse(final IColony originColony, final IColony colony)
    {
        final ColonyConnection indirect = originColony.getConnectionManager().getIndirectlyConnectedColonies().get(colony.getID());
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            if (building instanceof BuildingGateHouse
                  && (building.getPosition().equals(pos) || indirect != null && !pos.equals(BlockPos.ZERO) && indirect.pos.equals(pos))
                  && colony.getWorld().getBlockEntity(building.getPosition()) instanceof final TileEntityColonyBuilding gateHouse)
            {
                return gateHouse;
            }
        }
        return null;
    }
}
