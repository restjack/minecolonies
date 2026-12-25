package com.minecolonies.core.network.messages.client.colony;
import com.minecolonies.api.util.BufUtils;

import com.ldtteam.common.network.AbstractPlayMessage;
import com.ldtteam.common.network.PlayMessageType;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.client.gui.map.WindowColonyMap;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/**
 * Add or Update a AbstractBuilding.View to a ColonyView on the client.
 */
public class ColonyListMessage extends AbstractPlayMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forBothSides(Constants.MOD_ID, "colony_list", ColonyListMessage::new);

    /**
     * List of colonies
     */
    private final List<IColony> colonies;

    /**
     * The received list, read by the client only: what a client sends is just the request for it.
     */
    private final byte[] received;

    public ColonyListMessage()
    {
        this(Collections.emptyList());
    }

    /**
     * Creates a message to handle colony views.
     */
    public ColonyListMessage(final List<IColony> colonies)
    {
        super(TYPE);
        this.colonies = colonies;
        this.received = null;
    }

    protected ColonyListMessage(@NotNull final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        colonies = null;
        received = new byte[buf.readableBytes()];
        buf.readBytes(received);
    }

    /**
     * Reads the received list.
     */
    private List<ColonyInfo> readColonies()
    {
        return BufUtils.readList(new FriendlyByteBuf(Unpooled.wrappedBuffer(received)), b -> {
            final ColonyInfo info = new ColonyInfo(b.readInt());
            info.center = b.readBlockPos();
            info.name = b.readUtf(32767);
            info.citizencount = b.readInt();
            info.owner = b.readUtf(32767);
            info.prestige = b.readInt();
            return info;
        });
    }

    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        BufUtils.writeCollection(buf, colonies, (b, colony) ->{
            b.writeInt(colony.getID());
            b.writeBlockPos(colony.getCenter());
            b.writeUtf(colony.getName());
            b.writeInt(colony.getCitizenManager().getCurrentCitizenCount());
            b.writeUtf(colony.getPermissions().getOwnerName());
            b.writeInt(colony.getServerBuildingManager().getColonyPrestige());
        });
    }

    @Override
    protected void onClientExecute(final IPayloadContext context, final Player player)
    {
        WindowColonyMap.setColonies(readColonies());
    }

    @Override
    protected void onServerExecute(final IPayloadContext context, final ServerPlayer player)
    {
        new ColonyListMessage(IColonyManager.getInstance().getColonies(player.level())).sendToPlayer(player);
    }

    public static class ColonyInfo
    {
        private final int      id;
        private       BlockPos center;
        private       String   name;
        private       int      citizencount;
        private       String   owner;
        private       int      prestige;

        public ColonyInfo(final int id)
        {
            this.id = id;
        }

        public int getId()
        {
            return id;
        }

        public BlockPos getCenter()
        {
            return center;
        }

        public String getName()
        {
            return name;
        }

        public int getCitizencount()
        {
            return citizencount;
        }

        public String getOwner()
        {
            return owner;
        }

        public int getPrestige() {
            return prestige;
        }
    }
}
