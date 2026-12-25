package com.minecolonies.core.gametest;

import com.ldtteam.structurize.Network;
import com.ldtteam.structurize.Structurize;
import com.ldtteam.structurize.api.util.constant.Constants;
import com.ldtteam.structurize.blockentities.interfaces.IBlueprintDataProviderBE;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintTagUtils;
import com.ldtteam.structurize.client.rendertask.tasks.BoxPreviewData;
import com.ldtteam.structurize.network.NetworkChannel;
import com.ldtteam.structurize.network.NetworkContext;
import com.ldtteam.structurize.network.WrappedMessage;
import com.ldtteam.structurize.network.messages.AddRemoveTagMessage;
import com.ldtteam.structurize.network.messages.BlueprintSyncMessage;
import com.ldtteam.structurize.network.messages.BuildToolPlacementMessage;
import com.ldtteam.structurize.network.messages.BuildToolPlacementMessage.HandlerType;
import com.ldtteam.structurize.network.messages.ClientBlueprintRequestMessage;
import com.ldtteam.structurize.network.messages.IMessage;
import com.ldtteam.structurize.network.messages.NotifyClientAboutStructurePacksMessage;
import com.ldtteam.structurize.network.messages.SaveScanMessage;
import com.ldtteam.structurize.network.messages.ScanOnServerMessage;
import com.ldtteam.structurize.network.messages.TransferStructurePackToClient;
import com.ldtteam.structurize.placement.SimplePlacementContext;
import com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers;
import com.ldtteam.structurize.storage.ISurvivalBlueprintHandler;
import com.ldtteam.structurize.storage.ServerStructurePackLoader;
import com.ldtteam.structurize.storage.ServerStructurePackLoader.ServerLoadingState;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.storage.SurvivalBlueprintHandlers;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.util.PlacementSettings;
import com.ldtteam.structurize.util.RotationMirror;
import com.ldtteam.structurize.util.ScanToolData;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.items.ModItems;
import com.minecolonies.core.placementhandlers.main.SuppliesHandler;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static com.minecolonies.core.gametest.MinecoloniesGameTests.makeConnectedCreativePlayer;
import static com.minecolonies.core.gametest.MinecoloniesGameTests.makeConnectedSurvivalPlayer;
import static com.minecolonies.core.gametest.MinecoloniesGameTests.removeConnectedTestPlayer;

/**
 * The checks of Structurize's messages, run on a server with real players and the MineColonies handlers. Every message takes the way a received packet takes: serialized, then
 * through the channel. One glob: {@code minecolonies:structurizemsg_*}.
 */
public final class StructurizeMessageGameTests
{
    static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
      Map.entry("structurizemsg_instant_placement_is_creative", StructurizeMessageGameTests::instant_placement_is_creative),
      Map.entry("structurizemsg_survival_placement_works", StructurizeMessageGameTests::survival_placement_works),
      Map.entry("structurizemsg_scan_needs_tool_and_area", StructurizeMessageGameTests::scan_needs_tool_and_area),
      Map.entry("structurizemsg_scan_size_limit", StructurizeMessageGameTests::scan_size_limit),
      Map.entry("structurizemsg_upload_only_on_request", StructurizeMessageGameTests::upload_only_on_request),
      Map.entry("structurizemsg_upload_stays_in_player_folder", StructurizeMessageGameTests::upload_stays_in_player_folder),
      Map.entry("structurizemsg_tags_need_tool_and_limits", StructurizeMessageGameTests::tags_need_tool_and_limits),
      Map.entry("structurizemsg_direction_checked_before_decoding", StructurizeMessageGameTests::direction_checked_before_decoding),
      Map.entry("structurizemsg_split_messages_per_player", StructurizeMessageGameTests::split_messages_per_player),
      Map.entry("structurizemsg_split_message_to_client", StructurizeMessageGameTests::split_message_to_client),
      Map.entry("structurizemsg_pack_sync_state", StructurizeMessageGameTests::pack_sync_state),
      Map.entry("structurizemsg_pack_sync_once_per_login", StructurizeMessageGameTests::pack_sync_once_per_login),
      Map.entry("structurizemsg_banner_needs_item", StructurizeMessageGameTests::banner_needs_item));

    private static final String PACK        = "Caledonia";
    private static final String SMALL       = "decorations/planning/small.blueprint";
    private static final String SUPPLY_PACK = "Minecolonies Original";
    private static final String SUPPLY_CAMP = "decorations/supplies/supplycamp.blueprint";
    private static final String UPLOAD_PACK = "gametest upload";
    private static final int    TEST_ID     = 10000;

    private StructurizeMessageGameTests()
    {
    }

    // ------------------------------------------------- fixtures -------------------------------------------------

    /**
     * A received packet's context: work runs at once.
     */
    private static IPayloadContext context(final Player player, final PacketFlow flow)
    {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[] {IPayloadContext.class}, (proxy, method, args) ->
            switch (method.getName())
            {
                case "player" -> player;
                case "flow" -> flow;
                case "enqueueWork" ->
                {
                    ((Runnable) args[0]).run();
                    yield CompletableFuture.completedFuture(null);
                }
                default -> throw new UnsupportedOperationException(method.getName());
            });
    }

    private static void invoke(final String name, final Object... args)
    {
        try
        {
            for (final Method method : NetworkChannel.class.getDeclaredMethods())
            {
                if (method.getName().equals(name))
                {
                    method.setAccessible(true);
                    method.invoke(Network.getNetwork(), args);
                    return;
                }
            }
            throw new IllegalStateException("no method " + name);
        }
        catch (final java.lang.reflect.InvocationTargetException e)
        {
            throw new IllegalStateException(name + " failed: " + e.getCause(), e.getCause());
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static void receive(final int id, final byte[] data, final Player player, final PacketFlow flow)
    {
        Network.getNetwork().handleMessage(id, data, context(player, flow));
    }

    /**
     * The packets the channel sends for a message, split when it is too big for one.
     */
    private static List<WrappedMessage> packets(final IMessage message)
    {
        final List<WrappedMessage> packets = new ArrayList<>();
        invoke("handleSplitting", message, (Consumer<Object>) payload -> packets.add((WrappedMessage) payload));
        return packets;
    }

    /**
     * The player's client sends a message.
     */
    private static void send(final ServerPlayer player, final IMessage message)
    {
        for (final WrappedMessage packet : packets(message))
        {
            receive(packet.messageId(), packet.data(), player, PacketFlow.SERVERBOUND);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Class<? extends IMessage>, Integer> ids()
    {
        try
        {
            final var field = NetworkChannel.class.getDeclaredField("messageTypeToIdMap");
            field.setAccessible(true);
            return (Map<Class<? extends IMessage>, Integer>) field.get(Network.getNetwork());
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /**
     * How many messages of the type the server sent this player since the last call.
     */
    private static int sent(final ServerPlayer player, final Class<? extends IMessage> type)
    {
        final int id = ids().get(type);
        final EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        // While the server ticks, sent packets wait for the next flush.
        channel.flush();
        int count = 0;
        Object packet;
        while ((packet = channel.readOutbound()) != null)
        {
            if (packet instanceof final ClientboundCustomPayloadPacket custom && custom.payload() instanceof final WrappedMessage wrapped && wrapped.messageId() == id)
            {
                count++;
            }
        }
        return count;
    }

    private static void stand(final ServerPlayer player, final BlockPos pos)
    {
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
    }

    private static BuildToolPlacementMessage placement(final HandlerType type, final String handler, final String pack, final String path, final BlockPos pos)
    {
        return new BuildToolPlacementMessage(type, handler, pack, path, pos, Rotation.NONE, Mirror.NONE);
    }

    /**
     * Counts the blueprint's blocks that stand in the world with its anchor at the position.
     */
    private static int placedBlocks(final ServerLevel level, final Blueprint blueprint, final BlockPos pos)
    {
        final BlockPos origin = pos.subtract(blueprint.getPrimaryBlockOffset());
        int placed = 0;
        for (final BlockInfo info : blueprint.getBlockInfoAsList())
        {
            if (info.getState() != null && !info.getState().isAir() && !info.getState().is(Blocks.STONE) && level.getBlockState(origin.offset(info.getPos())).is(info.getState().getBlock()))
            {
                placed++;
            }
        }
        return placed;
    }

    /**
     * Keeps what reached it: the survival way of placing a blueprint.
     */
    private static final class RecordingHandler implements ISurvivalBlueprintHandler
    {
        private static final String ID = "minecolonies:gametest_recording";

        private static final List<String> CALLS = new ArrayList<>();

        @Override
        public String getId()
        {
            return ID;
        }

        @Override
        public Component getDisplayName()
        {
            return Component.literal(ID);
        }

        @Override
        public boolean canHandle(final Blueprint blueprint, final ClientLevel level, final Player player, final BlockPos pos, final PlacementSettings placementSettings)
        {
            return false;
        }

        @Override
        public void handle(final Blueprint blueprint,
          final String structurePackId,
          final String blueprintPath,
          final boolean clientPack,
          final Level level,
          final Player player,
          final BlockPos pos,
          final PlacementSettings placementSettings)
        {
            CALLS.add(player.getUUID() + " " + clientPack + " "
              + StructurePacks.getStructurePack(structurePackId).getSubPath(blueprint.getFilePath().resolve(blueprint.getFileName() + ".blueprint")));
        }
    }

    // ------------------------------------------------- placement -------------------------------------------------

    /**
     * The types Complete and Pretty place the blueprint for a creative player only.
     */
    public static void instant_placement_is_creative(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Blueprint blueprint = StructurePacks.getBlueprintFuture(PACK, SMALL).join();
        helper.assertTrue(blueprint != null, "fixture: the blueprint did not load");
        final ServerPlayer survival = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer creative = makeConnectedCreativePlayer(helper);
        final BlockPos complete = helper.absolutePos(new BlockPos(20, 5, 20));
        final BlockPos pretty = helper.absolutePos(new BlockPos(60, 5, 20));
        final BlockPos allowed = helper.absolutePos(new BlockPos(20, 5, 60));
        stand(survival, complete);
        stand(creative, allowed);
        send(survival, placement(HandlerType.Complete, "", PACK, SMALL, complete));
        send(survival, placement(HandlerType.Pretty, "", PACK, SMALL, pretty));
        send(creative, placement(HandlerType.Complete, "", PACK, SMALL, allowed));

        helper.runAfterDelay(200, () -> {
            final int byCreative = placedBlocks(level, blueprint, allowed);
            final int byComplete = placedBlocks(level, blueprint, complete);
            final int byPretty = placedBlocks(level, blueprint, pretty);
            removeConnectedTestPlayer(survival);
            removeConnectedTestPlayer(creative);
            helper.assertTrue(byCreative > 0, "the creative player's placement placed nothing");
            helper.assertTrue(byComplete == 0, "Complete placed " + byComplete + " blocks for a survival player");
            helper.assertTrue(byPretty == 0, "Pretty placed " + byPretty + " blocks for a survival player");
            helper.succeed();
        });
    }

    /**
     * A survival player's supply camp goes through the MineColonies handler as before, and costs the item.
     */
    public static void survival_placement_works(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Blueprint blueprint = StructurePacks.getBlueprintFuture(SUPPLY_PACK, SUPPLY_CAMP).join();
        helper.assertTrue(blueprint != null, "fixture: the supply camp did not load");
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(30, 5, 30));
        // A turned camp on solid ground with air above it, as the supply window asks for.
        blueprint.setRotationMirror(RotationMirror.of(Rotation.CLOCKWISE_90, Mirror.NONE), level);
        final BlockPos corner = pos.subtract(blueprint.getPrimaryBlockOffset());
        final int ground = BlueprintTagUtils.getNumberOfGroundLevels(blueprint, 1) - 1;
        for (int x = 0; x < blueprint.getSizeX(); x++)
        {
            for (int z = 0; z < blueprint.getSizeZ(); z++)
            {
                for (int y = 0; y < blueprint.getSizeY(); y++)
                {
                    level.setBlock(corner.offset(x, y, z), y <= ground ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        final int before = placedBlocks(level, blueprint, pos);
        stand(player, pos.above(30));
        player.getInventory().add(new ItemStack(ModItems.supplyCamp));
        send(player, new BuildToolPlacementMessage(HandlerType.Survival, SuppliesHandler.ID, SUPPLY_PACK, SUPPLY_CAMP, pos, Rotation.CLOCKWISE_90, Mirror.NONE));

        helper.runAfterDelay(200, () -> {
            final int placed = placedBlocks(level, blueprint, pos);
            final boolean hasItem = player.getInventory().contains(new ItemStack(ModItems.supplyCamp));
            removeConnectedTestPlayer(player);
            helper.assertTrue(placed > before, "the supply camp was not placed: " + before + " to " + placed);
            helper.assertTrue(!hasItem, "the supply camp item is still in the inventory");
            helper.succeed();
        });
    }

    // ------------------------------------------------- scans -------------------------------------------------

    private static ScanOnServerMessage scan(final BlockPos from, final BlockPos to)
    {
        return new ScanOnServerMessage(new ScanToolData.Slot("gametest", new BoxPreviewData(from, to, Optional.empty())), true);
    }

    private static ItemStack scanTool()
    {
        return new ItemStack(com.ldtteam.structurize.items.ModItems.scanTool.get());
    }

    /**
     * A scan needs the scan tool in a hand and a loaded area near the player; a survival player with the tool can scan.
     */
    public static void scan_needs_tool_and_area(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer creative = makeConnectedCreativePlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(10, 1, 10));
        final BlockPos loaded = pos.offset(300, 0, 0);
        level.getChunkAt(loaded);
        level.setChunkForced(loaded.getX() >> 4, loaded.getZ() >> 4, true);
        try
        {
            stand(player, pos);
            stand(creative, pos);
            sent(player, SaveScanMessage.class);
            sent(creative, SaveScanMessage.class);

            send(player, scan(pos, pos.offset(2, 2, 2)));
            helper.assertTrue(sent(player, SaveScanMessage.class) == 0, "a player without the scan tool got a scan");

            player.setItemInHand(InteractionHand.MAIN_HAND, scanTool());
            send(player, scan(pos, pos.offset(2, 2, 2)));
            helper.assertTrue(sent(player, SaveScanMessage.class) == 1, "a survival player with the scan tool got no scan");
            final BlockPos building = pos.offset(40, 0, 0);
            for (int x = 0; x <= 60; x += 4)
            {
                level.getChunkAt(building.offset(x, 0, 0));
                level.getChunkAt(building.offset(x, 0, 3));
            }
            send(player, scan(building, building.offset(60, 2, 3)));
            helper.assertTrue(sent(player, SaveScanMessage.class) == 1, "a survival player got no scan of a building 40 blocks away");

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.OFF_HAND, scanTool());
            send(player, scan(pos, pos.offset(2, 2, 2)));
            helper.assertTrue(sent(player, SaveScanMessage.class) == 1, "a survival player with the scan tool in the off hand got no scan");

            send(player, scan(loaded, loaded.offset(2, 2, 2)));
            helper.assertTrue(sent(player, SaveScanMessage.class) == 0, "a survival player got a scan of an area 300 blocks away");
            creative.setItemInHand(InteractionHand.MAIN_HAND, scanTool());
            send(creative, scan(loaded, loaded.offset(2, 2, 2)));
            helper.assertTrue(sent(creative, SaveScanMessage.class) == 1, "a creative player got no scan of a loaded area 300 blocks away");

            final BlockPos unloaded = pos.offset(20000, 0, 20000);
            helper.assertTrue(!level.hasChunkAt(unloaded), "fixture: the far area is loaded");
            send(creative, scan(unloaded, unloaded.offset(2, 2, 2)));
            helper.assertTrue(sent(creative, SaveScanMessage.class) == 0, "a scan of an area that is not loaded was sent");
            helper.assertTrue(!level.hasChunkAt(unloaded), "a scan loaded the chunks of its area");
        }
        finally
        {
            level.setChunkForced(loaded.getX() >> 4, loaded.getZ() >> 4, false);
            removeConnectedTestPlayer(player);
            removeConnectedTestPlayer(creative);
        }
        helper.succeed();
    }

    /**
     * The block limit holds for boxes whose volume does not fit an int, and for the scan by shift-right-click.
     */
    public static void scan_size_limit(final GameTestHelper helper)
    {
        final ServerPlayer player = makeConnectedCreativePlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(10, 1, 10));
        try
        {
            stand(player, pos);
            final ItemStack tool = scanTool();
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            sent(player, SaveScanMessage.class);
            // 65536 * 65536 is 0 as an int
            for (final BlockPos to : List.of(pos.offset(65535, 0, 65535), pos.offset(100, 100, 100)))
            {
                send(player, scan(pos, to));
                helper.assertTrue(sent(player, SaveScanMessage.class) == 0, "a scan above the block limit was sent");
                com.ldtteam.structurize.items.AbstractItemWithPosSelector.setBounds(tool, pos, to);
                player.setShiftKeyDown(true);
                tool.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
                helper.assertTrue(sent(player, SaveScanMessage.class) == 0, "a scan by click above the block limit was sent");
            }
            com.ldtteam.structurize.items.AbstractItemWithPosSelector.setBounds(tool, pos, pos.offset(2, 2, 2));
            tool.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
            helper.assertTrue(sent(player, SaveScanMessage.class) == 1, "a small scan by click was not sent");
        }
        finally
        {
            removeConnectedTestPlayer(player);
        }
        helper.succeed();
    }

    // ------------------------------------------------- uploads -------------------------------------------------

    private static final Path CLIENT_PACKS = Path.of(Constants.BLUEPRINT_FOLDER, Constants.CLIENT_FOLDER);

    private static BlueprintSyncMessage answer(final BuildToolPlacementMessage placement, final byte[] data)
    {
        return new BlueprintSyncMessage(new ClientBlueprintRequestMessage(placement), data);
    }

    private static void delete(final Path folder)
    {
        if (!Files.exists(folder))
        {
            return;
        }
        try (final Stream<Path> paths = Files.walk(folder))
        {
            for (final Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList())
            {
                Files.delete(path);
            }
        }
        catch (final IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static void allowUploads(final boolean allow)
    {
        Structurize.getConfig().getServer().allowPlayerSchematics.set(allow);
    }

    /**
     * With player schematics allowed, a player's own blueprint is stored and placed when the server asked for it, once per request.
     */
    public static void upload_only_on_request(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final byte[] data = StructurePacks.getBlueprintData(PACK, SMALL);
        final Blueprint blueprint = StructurePacks.getBlueprintFuture(PACK, SMALL).join();
        SurvivalBlueprintHandlers.registerHandler(new RecordingHandler());
        RecordingHandler.CALLS.clear();
        final ServerPlayer creative = makeConnectedCreativePlayer(helper);
        final ServerPlayer survival = makeConnectedSurvivalPlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(20, 5, 20));
        final Path creativeFolder = CLIENT_PACKS.resolve(creative.getUUID().toString());
        final Path survivalFolder = CLIENT_PACKS.resolve(survival.getUUID().toString());
        allowUploads(true);
        sent(creative, ClientBlueprintRequestMessage.class);
        sent(survival, ClientBlueprintRequestMessage.class);

        final BuildToolPlacementMessage unasked = placement(HandlerType.Survival, RecordingHandler.ID, UPLOAD_PACK, "scans/unasked.blueprint", pos);
        send(survival, answer(unasked, data));

        final BuildToolPlacementMessage own = placement(HandlerType.Survival, RecordingHandler.ID, UPLOAD_PACK, "scans/deep/own.blueprint", pos);
        send(survival, own);
        final int asked = sent(survival, ClientBlueprintRequestMessage.class);
        send(survival, answer(own, data));
        send(survival, answer(own, data));

        // A client on Windows names the file with backslashes.
        final BuildToolPlacementMessage instant = placement(HandlerType.Complete, "", UPLOAD_PACK, "scans\\instant.blueprint", pos);
        send(creative, instant);
        send(creative, answer(instant, data));

        // Not a blueprint file
        final BuildToolPlacementMessage broken = placement(HandlerType.Survival, RecordingHandler.ID, UPLOAD_PACK, "scans/broken.blueprint", pos);
        send(survival, broken);
        send(survival, answer(broken, new byte[] {1, 2, 3}));

        helper.runAfterDelay(200, () -> {
            allowUploads(false);
            final boolean unaskedStored = Files.exists(survivalFolder.resolve(UPLOAD_PACK).resolve("scans/unasked.blueprint"));
            final boolean brokenStored = Files.exists(survivalFolder.resolve(UPLOAD_PACK).resolve("scans/broken.blueprint"));
            final boolean ownStored = Files.exists(survivalFolder.resolve(UPLOAD_PACK).resolve("scans/deep/own.blueprint"));
            final int placed = placedBlocks(level, blueprint, pos);
            final List<String> calls = List.copyOf(RecordingHandler.CALLS);
            delete(creativeFolder);
            delete(survivalFolder);
            removeConnectedTestPlayer(creative);
            removeConnectedTestPlayer(survival);
            helper.assertTrue(asked == 1, "the server asked " + asked + " times for the blueprint of an unknown pack");
            helper.assertTrue(ownStored, "the requested blueprint was not stored");
            helper.assertTrue(placed > 0, "the creative player's own blueprint was not placed");
            helper.assertTrue(!unaskedStored, "a blueprint the server did not ask for was stored");
            helper.assertTrue(!brokenStored, "a file that is no blueprint was stored");
            helper.assertTrue(calls.equals(List.of(survival.getUUID() + " true scans/deep/own.blueprint")), "the survival handler was called with " + calls);
            helper.succeed();
        });
    }

    /**
     * A blueprint whose pack id or path leaves the player's folder is not stored.
     */
    public static void upload_stays_in_player_folder(final GameTestHelper helper)
    {
        final byte[] data = StructurePacks.getBlueprintData(PACK, SMALL);
        final ServerPlayer player = makeConnectedCreativePlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(20, 5, 20));
        final Path folder = CLIENT_PACKS.resolve(player.getUUID().toString());
        final Path outsidePack = CLIENT_PACKS.resolve("gametest_outside");
        final Path outsideFile = CLIENT_PACKS.resolve("gametest_absolute").toAbsolutePath();
        allowUploads(true);
        // The player's pack exists already.
        final BuildToolPlacementMessage own = placement(HandlerType.Pretty, "", UPLOAD_PACK, "own.blueprint", pos);
        send(player, own);
        send(player, answer(own, data));
        helper.runAfterDelay(60, () -> {
            for (final BuildToolPlacementMessage message : List.of(
              placement(HandlerType.Pretty, "", "../gametest_outside", "a.blueprint", pos),
              placement(HandlerType.Pretty, "", UPLOAD_PACK, outsideFile.resolve("a.blueprint").toString(), pos),
              placement(HandlerType.Pretty, "", UPLOAD_PACK, "a.txt", pos)))
            {
                send(player, message);
                send(player, answer(message, data));
            }
        });
        helper.runAfterDelay(200, () -> {
            allowUploads(false);
            final boolean ownStored = Files.exists(folder.resolve(UPLOAD_PACK).resolve("own.blueprint"));
            final boolean text = Files.exists(folder.resolve(UPLOAD_PACK).resolve("a.txt"));
            final boolean byPack = Files.exists(outsidePack);
            final boolean byPath = Files.exists(outsideFile);
            delete(folder);
            delete(outsidePack);
            delete(outsideFile);
            removeConnectedTestPlayer(player);
            helper.assertTrue(ownStored, "the player's blueprint was not stored");
            helper.assertTrue(!byPack, "a pack id led out of the player's folder");
            helper.assertTrue(!byPath, "a blueprint path led out of the player's folder");
            helper.assertTrue(!text, "a file without the blueprint extension was stored");
            helper.succeed();
        });
    }

    // ------------------------------------------------- tags -------------------------------------------------

    /**
     * Tags of a building change for a creative player or one who holds the tag tool, near the building, within the limits.
     */
    public static void tags_need_tool_and_limits(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final BlockPos anchor = helper.absolutePos(new BlockPos(10, 1, 10));
        level.setBlock(anchor, ModBlocks.blockHutTownHall.defaultBlockState(), 3);
        final IBlueprintDataProviderBE hut = (IBlueprintDataProviderBE) level.getBlockEntity(anchor);
        final ServerPlayer survival = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer creative = makeConnectedCreativePlayer(helper);
        final BlockPos tagPos = new BlockPos(1, 2, 3);
        try
        {
            stand(survival, anchor);
            stand(creative, anchor);
            hut.setPositionedTags(new HashMap<>(Map.of(tagPos, new ArrayList<>(List.of("work")))));

            send(survival, new AddRemoveTagMessage(true, "sit", tagPos, anchor));
            send(survival, new AddRemoveTagMessage(false, "work", tagPos, anchor));
            helper.assertTrue(hut.getPositionedTags().equals(Map.of(tagPos, List.of("work"))), "a player without the tag tool changed tags: " + hut.getPositionedTags());

            survival.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(com.ldtteam.structurize.items.ModItems.tagTool.get()));
            stand(survival, anchor.offset(400, 0, 0));
            send(survival, new AddRemoveTagMessage(false, "work", tagPos, anchor));
            helper.assertTrue(hut.getPositionedTags().equals(Map.of(tagPos, List.of("work"))), "a player 400 blocks away changed tags: " + hut.getPositionedTags());

            stand(survival, anchor.offset(40, 0, 0));
            send(survival, new AddRemoveTagMessage(false, "work", tagPos, anchor));
            helper.assertTrue(hut.getPositionedTags().isEmpty(), "a player with the tag tool could not remove a tag: " + hut.getPositionedTags());

            send(creative, new AddRemoveTagMessage(true, "sit", tagPos, anchor));
            helper.assertTrue(hut.getPositionedTags().equals(Map.of(tagPos, List.of("sit"))), "a creative player could not add a tag: " + hut.getPositionedTags());
            send(creative, new AddRemoveTagMessage(true, "a".repeat(100), tagPos, anchor));
            helper.assertTrue(hut.getPositionedTags().equals(Map.of(tagPos, List.of("sit"))), "a tag of 100 characters was added");

            final Map<BlockPos, List<String>> many = new HashMap<>();
            for (int i = 0; i < 1024; i++)
            {
                many.put(new BlockPos(i % 32, 0, i / 32), new ArrayList<>(List.of("sit")));
            }
            hut.setPositionedTags(many);
            send(creative, new AddRemoveTagMessage(true, "sit", new BlockPos(0, 1, 0), anchor));
            helper.assertTrue(hut.getPositionedTags().size() == 1024, "a building has more than 1024 tags");
            send(creative, new AddRemoveTagMessage(false, "sit", BlockPos.ZERO, anchor));
            helper.assertTrue(hut.getPositionedTags().size() == 1023, "a tag of a building with the most tags could not be removed");
        }
        finally
        {
            removeConnectedTestPlayer(survival);
            removeConnectedTestPlayer(creative);
        }
        helper.succeed();
    }

    // ------------------------------------------------- channel -------------------------------------------------

    /**
     * Carries an amount of data to one side and notes how it arrived.
     */
    private static class DataMessage implements IMessage
    {
        private static final List<DataMessage> ARRIVED = new ArrayList<>();
        private static       int               decoded = 0;

        private final byte[]      data;
        private final LogicalSide side;
        private       Player      receiver;
        private       boolean     onServer;

        private DataMessage(final byte[] data, final LogicalSide side)
        {
            this.data = data;
            this.side = side;
        }

        private DataMessage(final FriendlyByteBuf buf, final LogicalSide side)
        {
            this(buf.readByteArray(), side);
            decoded++;
        }

        @Override
        public void toBytes(final FriendlyByteBuf buf)
        {
            buf.writeByteArray(data);
        }

        @Override
        public LogicalSide getExecutionSide()
        {
            return side;
        }

        @Override
        public void onExecute(final NetworkContext context, final boolean isLogicalServer)
        {
            receiver = context.payload().player();
            onServer = isLogicalServer;
            ARRIVED.add(this);
        }
    }

    private static final class ToServer extends DataMessage
    {
        private ToServer(final byte[] data)
        {
            super(data, LogicalSide.SERVER);
        }

        private ToServer(final FriendlyByteBuf buf)
        {
            super(buf, LogicalSide.SERVER);
        }
    }

    private static final class ToClient extends DataMessage
    {
        private ToClient(final byte[] data)
        {
            super(data, LogicalSide.CLIENT);
        }

        private ToClient(final FriendlyByteBuf buf)
        {
            super(buf, LogicalSide.CLIENT);
        }
    }

    /**
     * The side a message class says it runs on, asked without its content.
     */
    private static LogicalSide sideOf(final Class<? extends IMessage> type)
    {
        if (DataMessage.class.isAssignableFrom(type))
        {
            return type == ToServer.class ? LogicalSide.SERVER : LogicalSide.CLIENT;
        }
        try
        {
            final var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return ((IMessage) ((sun.misc.Unsafe) field.get(null)).allocateInstance(type)).getExecutionSide();
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static void registerDataMessages()
    {
        DataMessage.ARRIVED.clear();
        DataMessage.decoded = 0;
        invoke("registerMessage", TEST_ID, ToServer.class, (Function<FriendlyByteBuf, ToServer>) ToServer::new, LogicalSide.SERVER);
        invoke("registerMessage", TEST_ID + 1, ToClient.class, (Function<FriendlyByteBuf, ToClient>) ToClient::new, LogicalSide.CLIENT);
    }

    private static byte[] bytes(final int size, final int seed)
    {
        final byte[] data = new byte[size];
        new java.util.Random(seed).nextBytes(data);
        return data;
    }

    /**
     * A message for the other side is dropped before it is decoded, sent whole or split; the side a message is registered for is the side it runs on.
     */
    public static void direction_checked_before_decoding(final GameTestHelper helper)
    {
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        try
        {
            for (final Map.Entry<Class<? extends IMessage>, Integer> entry : ids().entrySet())
            {
                helper.assertTrue(Network.getNetwork().getMessagesTypes().get(entry.getValue()).getExecutionSide() == sideOf(entry.getKey()),
                  entry.getKey().getSimpleName() + " is registered for another side than it runs on");
            }

            registerDataMessages();
            final byte[] wrong = packets(new ToClient(bytes(100, 1))).getFirst().data();
            receive(TEST_ID + 1, wrong, player, PacketFlow.SERVERBOUND);
            helper.assertTrue(DataMessage.decoded == 0, "the server decoded a message for the client");
            // (the client splits a message above 943718 bytes)
            for (final WrappedMessage packet : packets(new ToClient(bytes(1_000_000, 1))))
            {
                receive(packet.messageId(), packet.data(), player, PacketFlow.SERVERBOUND);
            }
            helper.assertTrue(DataMessage.decoded == 0, "the server decoded a split message for the client");
            receive(TEST_ID, wrong, player, PacketFlow.CLIENTBOUND);
            helper.assertTrue(DataMessage.decoded == 0, "the client decoded a message for the server");

            receive(TEST_ID, wrong, player, PacketFlow.SERVERBOUND);
            receive(TEST_ID + 1, wrong, player, PacketFlow.CLIENTBOUND);
            helper.assertTrue(DataMessage.ARRIVED.size() == 2, "a message did not arrive at its own side");

            // a length above the bytes that follow it
            final FriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            buf.writeUtf("pack");
            buf.writeBoolean(true);
            buf.writeInt(1000);
            buf.writeByte(1);
            boolean refused = false;
            try
            {
                new TransferStructurePackToClient(buf);
            }
            catch (final io.netty.handler.codec.DecoderException e)
            {
                refused = true;
            }
            helper.assertTrue(refused, "a pack transfer with a length above its content was read");
        }
        finally
        {
            removeConnectedTestPlayer(player);
        }
        helper.succeed();
    }

    /**
     * Frames of two players with the same message number are kept apart, a normal large upload arrives, and a message above the limit does not.
     */
    public static void split_messages_per_player(final GameTestHelper helper)
    {
        final ServerPlayer one = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer two = makeConnectedSurvivalPlayer(helper);
        try
        {
            registerDataMessages();
            final List<WrappedMessage> first = sameNumber(packets(new ToServer(bytes(100_000, 1))));
            final List<WrappedMessage> second = sameNumber(packets(new ToServer(bytes(100_000, 2))));
            helper.assertTrue(first.size() == 4 && second.size() == 4, "fixture: " + first.size() + " and " + second.size() + " frames");
            for (int i = 0; i < 4; i++)
            {
                receive(0, first.get(i).data(), one, PacketFlow.SERVERBOUND);
                receive(0, second.get(i).data(), two, PacketFlow.SERVERBOUND);
            }
            helper.assertTrue(DataMessage.ARRIVED.size() == 2, DataMessage.ARRIVED.size() + " of 2 messages arrived");
            helper.assertTrue(DataMessage.ARRIVED.get(0).receiver == one && Arrays.equals(DataMessage.ARRIVED.get(0).data, bytes(100_000, 1)), "the first player's message is not whole");
            helper.assertTrue(DataMessage.ARRIVED.get(1).receiver == two && Arrays.equals(DataMessage.ARRIVED.get(1).data, bytes(100_000, 2)), "the second player's message is not whole");
            helper.assertTrue(DataMessage.ARRIVED.get(0).onServer, "a split message did not run as on the server");

            DataMessage.ARRIVED.clear();
            send(one, new ToServer(bytes(8_000_000, 3)));
            helper.assertTrue(DataMessage.ARRIVED.size() == 1 && Arrays.equals(DataMessage.ARRIVED.getFirst().data, bytes(8_000_000, 3)), "an upload of 8 MB did not arrive");
            DataMessage.ARRIVED.clear();
            send(one, new ToServer(bytes(9_000_000, 4)));
            helper.assertTrue(DataMessage.ARRIVED.isEmpty(), "an upload of 9 MB arrived");
            send(one, new ToServer(bytes(100_000, 5)));
            helper.assertTrue(DataMessage.ARRIVED.size() == 1, "a player could not send after a message above the limit");
        }
        finally
        {
            removeConnectedTestPlayer(one);
            removeConnectedTestPlayer(two);
        }
        helper.succeed();
    }

    /**
     * The same frames with message number 5.
     */
    private static List<WrappedMessage> sameNumber(final List<WrappedMessage> frames)
    {
        return frames.stream().map(frame -> {
            final FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(frame.data()));
            in.readVarInt();
            final FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
            out.writeVarInt(5);
            out.writeBytes(in);
            final byte[] data = new byte[out.readableBytes()];
            out.readBytes(data);
            return new WrappedMessage(frame.messageId(), data);
        }).toList();
    }

    /**
     * A large message to the client, as a structure pack, arrives whole and runs as on the client; the limit of a player does not apply to it.
     */
    public static void split_message_to_client(final GameTestHelper helper)
    {
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        try
        {
            registerDataMessages();
            final byte[] data = bytes(30_000_000, 6);
            for (final WrappedMessage packet : packets(new ToClient(data)))
            {
                receive(packet.messageId(), packet.data(), player, PacketFlow.CLIENTBOUND);
            }
            helper.assertTrue(DataMessage.ARRIVED.size() == 1 && Arrays.equals(DataMessage.ARRIVED.getFirst().data, data), "a message of 30 MB to the client did not arrive");
            helper.assertTrue(!DataMessage.ARRIVED.getFirst().onServer, "a split message to the client ran as on the server");
        }
        finally
        {
            removeConnectedTestPlayer(player);
        }
        helper.succeed();
    }

    // ------------------------------------------------- pack sync -------------------------------------------------

    private static void sync(final ServerPlayer player)
    {
        ServerStructurePackLoader.onClientSyncAttempt(Map.of(), player);
    }

    /**
     * A player who joins while the packs load is served after it, and so is everyone who joins later.
     */
    public static void pack_sync_state(final GameTestHelper helper)
    {
        final ServerLoadingState before = ServerStructurePackLoader.loadingState;
        final ServerPlayer early = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer late = makeConnectedSurvivalPlayer(helper);
        sent(early, NotifyClientAboutStructurePacksMessage.class);
        sent(late, NotifyClientAboutStructurePacksMessage.class);
        ServerStructurePackLoader.loadingState = ServerLoadingState.LOADING;
        sync(early);
        final int whileLoading = sent(early, NotifyClientAboutStructurePacksMessage.class);
        ServerStructurePackLoader.loadingState = ServerLoadingState.FINISHED_LOADING;
        helper.runAfterDelay(45, () -> {
            final int afterLoading = sent(early, NotifyClientAboutStructurePacksMessage.class);
            sync(late);
            final int later = sent(late, NotifyClientAboutStructurePacksMessage.class);
            ServerStructurePackLoader.loadingState = before;
            removeConnectedTestPlayer(early);
            removeConnectedTestPlayer(late);
            helper.assertTrue(whileLoading == 0 && afterLoading == 1, "a player who joined during loading got " + whileLoading + " and " + afterLoading + " answers");
            helper.assertTrue(later == 1, "a player who joined later got " + later + " answers");
            helper.succeed();
        });
    }

    /**
     * One sync per player and login.
     */
    public static void pack_sync_once_per_login(final GameTestHelper helper)
    {
        final ServerLoadingState before = ServerStructurePackLoader.loadingState;
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer other = makeConnectedSurvivalPlayer(helper);
        try
        {
            ServerStructurePackLoader.loadingState = ServerLoadingState.FINISHED_LOADING;
            sent(player, NotifyClientAboutStructurePacksMessage.class);
            sent(other, NotifyClientAboutStructurePacksMessage.class);
            sync(player);
            helper.assertTrue(sent(player, NotifyClientAboutStructurePacksMessage.class) == 1, "the first request was not answered");
            sync(player);
            helper.assertTrue(sent(player, NotifyClientAboutStructurePacksMessage.class) == 0, "a second request of the same login was answered");
            sync(other);
            helper.assertTrue(sent(other, NotifyClientAboutStructurePacksMessage.class) == 1, "another player's request was not answered");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
            sync(player);
            helper.assertTrue(sent(player, NotifyClientAboutStructurePacksMessage.class) == 1, "a request after a new login was not answered");
        }
        finally
        {
            ServerStructurePackLoader.loadingState = before;
            removeConnectedTestPlayer(player);
            removeConnectedTestPlayer(other);
        }
        helper.succeed();
    }

    // ------------------------------------------------- banners -------------------------------------------------

    /**
     * A banner costs its item, whether the place is empty or the same banner stands there (its removal gives that one back).
     */
    public static void banner_needs_item(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final BlockPos pos = helper.absolutePos(new BlockPos(5, 2, 5));
        final BlockState banner = Blocks.RED_BANNER.defaultBlockState();
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        for (final BlockState inWorld : List.of(Blocks.AIR.defaultBlockState(), banner))
        {
            level.setBlock(pos, inWorld, 3);
            final List<ItemStack> items = PlacementHandlers.getHandler(level, pos, banner)
              .getRequiredItems(level, pos, banner, null, new SimplePlacementContext(false, new PlacementSettings()));
            helper.assertTrue(items.size() == 1 && items.getFirst().is(Items.RED_BANNER) && items.getFirst().getCount() == 1, "a banner over " + inWorld + " needs " + items);
        }
        helper.succeed();
    }

    static void register(final net.neoforged.neoforge.event.RegisterGameTestsEvent event)
    {
        TESTS.forEach((name, test) -> event.registerTest(
          net.minecraft.resources.Identifier.fromNamespaceAndPath(com.minecolonies.api.util.constant.Constants.MOD_ID, name),
          info -> new MinecoloniesGameTestInstance(info, test),
          MinecoloniesGameTestRegistrar.isolatedColonyData(event, name)));
    }
}
