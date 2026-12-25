package com.minecolonies.core.gametest;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock;
import com.ldtteam.domumornamentum.block.MateriallyTexturedBlockManager;
import com.ldtteam.domumornamentum.client.model.data.MaterialTextureData;
import com.ldtteam.domumornamentum.recipe.ModRecipeTypes;
import com.ldtteam.domumornamentum.recipe.architectscutter.ArchitectsCutterRecipeInput;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintTagUtils;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.PlacementSettings;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.claim.IChunkClaimData;
import com.minecolonies.api.colony.connections.ColonyConnection;
import com.minecolonies.api.colony.connections.DiplomacyStatus;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.crafting.IRecipeStorage;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.crafting.RecipeStorage;
import com.minecolonies.api.inventory.container.ContainerCitizenInventory;
import com.minecolonies.api.inventory.container.ContainerCrafting;
import com.minecolonies.api.inventory.container.ContainerCraftingBrewingstand;
import com.minecolonies.api.inventory.container.ContainerCraftingFurnace;
import com.minecolonies.api.inventory.container.ContainerRack;
import com.minecolonies.api.items.ModItems;
import com.minecolonies.api.util.BufUtils;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.Utils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.colony.ColonyLimits;
import com.minecolonies.core.colony.buildings.modules.AbstractCraftingBuildingModule;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.WarehouseModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingWareHouse;
import com.minecolonies.core.network.messages.client.colony.ColonyListMessage;
import com.minecolonies.core.network.messages.server.DirectPlaceMessage;
import com.minecolonies.core.network.messages.server.PickupBlockMessage;
import com.minecolonies.core.network.messages.server.TransferRecipeCraftingTeachingMessage;
import com.minecolonies.core.network.messages.server.colony.OpenInventoryMessage;
import com.minecolonies.core.network.messages.server.colony.TeleportToColonyMessage;
import com.minecolonies.core.network.messages.server.colony.building.GiveToolMessage;
import com.minecolonies.core.network.messages.server.colony.building.OpenCraftingGUIMessage;
import com.minecolonies.core.network.messages.server.colony.building.TransferItemsRequestMessage;
import com.minecolonies.core.network.messages.server.colony.building.fields.FarmFieldPlotResizeMessage;
import com.minecolonies.core.network.messages.server.colony.building.warehouse.UpgradeWarehouseMessage;
import com.minecolonies.core.network.messages.server.colony.building.worker.AddRemoveRecipeMessage;
import com.minecolonies.core.network.messages.server.colony.citizen.TransferItemsToCitizenRequestMessage;
import com.minecolonies.core.placementhandlers.main.SuppliesHandler;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import com.minecolonies.core.tileentities.TileEntityRack;
import com.minecolonies.core.tileentities.TileEntityScarecrow;
import com.minecolonies.core.util.ChunkDataHelper;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_CHUNK_POS;
import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_CLAIM_DATA;
import static com.minecolonies.core.gametest.MinecoloniesGameTests.makeConnectedSurvivalPlayer;

/**
 * What the server checks before it acts on a message of a client window: every message is written to a buffer, decoded with the production codec and handled as the
 * given player, once in the way the window sends it and once with something the window never sends. One glob: {@code minecolonies:servermessages_*}.
 */
public final class ServerMessageGameTests
{
    private static final String PACK     = "Minecolonies Original";
    private static final String OTHER_PACK = "Medieval Oak";
    private static final String PACK_WITHOUT_GATEHOUSE = "Warped Netherlands";
    private static final int    FAR      = 200;
    private static final String NO_NUGGETS = "com.ldtteam.gatehouse.travel.cost";

    private ServerMessageGameTests()
    {
    }

    /**
     * Registers the group.
     */
    static void register(final RegisterGameTestsEvent event)
    {
        final Map<String, Consumer<GameTestHelper>> tests = new LinkedHashMap<>();
        tests.put("direct_place", ServerMessageGameTests::directPlace);
        tests.put("direct_place_registers", ServerMessageGameTests::directPlaceRegisters);
        tests.put("direct_place_without_blueprint", ServerMessageGameTests::directPlaceWithoutBlueprint);
        tests.put("pickup_block", ServerMessageGameTests::pickupBlock);
        tests.put("give_tool", ServerMessageGameTests::giveTool);
        tests.put("transfer_to_building", ServerMessageGameTests::transferToBuilding);
        tests.put("transfer_to_citizen", ServerMessageGameTests::transferToCitizen);
        tests.put("teach_crafting", ServerMessageGameTests::teachCrafting);
        tests.put("teach_smelting", ServerMessageGameTests::teachSmelting);
        tests.put("teach_brewing", ServerMessageGameTests::teachBrewing);
        tests.put("teach_cutter", ServerMessageGameTests::teachCutter);
        tests.put("open_inventory", ServerMessageGameTests::openInventory);
        tests.put("supplies", ServerMessageGameTests::supplies);
        tests.put("field_size", ServerMessageGameTests::fieldSize);
        tests.put("travel_target", ServerMessageGameTests::travelTarget);
        tests.put("travel_cost", ServerMessageGameTests::travelCost);
        tests.put("list_sizes", ServerMessageGameTests::listSizes);
        tests.put("claims_after_delete", ServerMessageGameTests::claimsAfterDelete);
        tests.put("claim_range", ServerMessageGameTests::claimRange);
        tests.put("brick_stairs_material", ServerMessageGameTests::brickStairsMaterial);
        tests.put("warehouse_upgrade", ServerMessageGameTests::warehouseUpgrade);
        tests.forEach((name, test) -> event.registerTest(
          Identifier.fromNamespaceAndPath(Constants.MOD_ID, "servermessages_" + name),
          info -> new MinecoloniesGameTestInstance(info, test),
          MinecoloniesGameTestRegistrar.isolatedColonyData(event, "servermessages_" + name)));
    }

    // ------------------------------------------------------------------------------------------------------------ fixture

    /**
     * Writes a message, decodes it with the codec of its type and handles it on the server as the player.
     */
    private static void send(final GameTestHelper helper, final ServerPlayer player, final PlayMessageType<?> type, final Consumer<RegistryFriendlyByteBuf> body)
    {
        final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try
        {
            body.accept(buf);
            final Object message = type.codec().decode(buf);
            helper.assertTrue(buf.readableBytes() == 0, message.getClass().getSimpleName() + " left " + buf.readableBytes() + " bytes");
            for (Class<?> c = message.getClass(); c != null; c = c.getSuperclass())
            {
                try
                {
                    final Method method = c.getDeclaredMethod("onExecute", IPayloadContext.class, ServerPlayer.class);
                    method.setAccessible(true);
                    method.invoke(message, null, player);
                    return;
                }
                catch (final NoSuchMethodException e)
                {
                    // declared higher up
                }
            }
            helper.assertTrue(false, "no handler in " + message.getClass());
        }
        catch (final InvocationTargetException e)
        {
            throw new IllegalStateException("the handler failed: " + e.getCause(), e.getCause());
        }
        catch (final IllegalAccessException e)
        {
            throw new IllegalStateException(e);
        }
        finally
        {
            buf.release();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void send(final GameTestHelper helper, final ServerPlayer player, final PlayMessageType<?> type, final Object message)
    {
        send(helper, player, type, (Consumer<RegistryFriendlyByteBuf>) buf -> ((StreamCodec) type.codec()).encode(buf, message));
    }

    /**
     * What every colony message starts with.
     */
    private static void colonyHead(final RegistryFriendlyByteBuf buf, final IColony colony)
    {
        buf.writeUtf(colony.getDimension().identifier().toString());
        buf.writeInt(colony.getID());
    }

    /**
     * What every building message starts with.
     */
    private static void buildingHead(final RegistryFriendlyByteBuf buf, final IBuilding building)
    {
        colonyHead(buf, building.getColony());
        buf.writeBlockPos(building.getID());
    }

    /**
     * A colony of the player with a town hall, on a stone floor.
     */
    private static IColony found(final GameTestHelper helper, final ServerPlayer owner, final int relX, final String name)
    {
        ColonyLimits.overrideMaxPerPlayer(null);
        final ServerLevel level = helper.getLevel();
        for (int x = -8; x < 40; x++)
        {
            for (int z = -8; z < 32; z++)
            {
                final BlockPos floor = helper.absolutePos(new BlockPos(relX + x, 0, z));
                level.setBlock(floor, Blocks.STONE.defaultBlockState(), 2);
                for (int y = 1; y < 6; y++)
                {
                    level.setBlock(floor.above(y), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        final BlockPos hall = helper.absolutePos(new BlockPos(relX, 1, 2));
        level.setChunkForced(hall.getX() >> 4, hall.getZ() >> 4, true);
        level.setBlock(hall, ModBlocks.blockHutTownHall.defaultBlockState(), 3);
        final TileEntityColonyBuilding hut = (TileEntityColonyBuilding) level.getBlockEntity(hall);
        hut.setPackName(PACK);
        hut.setBlueprintPath("fundamentals/townhall1.blueprint");
        final IColony colony = IColonyManager.getInstance().createColony(level, hall, owner, name, PACK);
        helper.assertTrue(colony != null, "no colony " + name);
        final IBuilding townHall = colony.getServerBuildingManager().addNewBuilding(hut, level);
        helper.assertTrue(townHall != null, "no town hall in " + name);
        townHall.setBuildingLevel(1);
        stand(owner, hall);
        return colony;
    }

    private static IBuilding hut(final GameTestHelper helper, final IColony colony, final Block block, final int relX, final String path)
    {
        return MinecoloniesGameTests.placeProductionBuilding(helper, colony, block, new BlockPos(relX, 1, 2), path);
    }

    private static void stand(final ServerPlayer player, final BlockPos pos)
    {
        player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
    }

    private static int count(final ServerPlayer player, final Item item)
    {
        return player.getInventory().countItem(item);
    }

    private static boolean told(final ServerPlayer player, final String key)
    {
        return MinecoloniesGameTests.drainChat(player).stream().anyMatch(line -> mentions(line, key));
    }

    private static boolean mentions(final Component line, final String key)
    {
        return line.getContents() instanceof final TranslatableContents contents && contents.getKey().equals(key) || line.getSiblings().stream().anyMatch(s -> mentions(s, key));
    }

    private static int inBuilding(final IBuilding building, final Predicate<ItemStack> predicate)
    {
        return InventoryUtils.getItemCountInItemHandler(building.getTileEntity().getInventory(), predicate);
    }

    private static ItemStack named(final Item item, final int count, final String name)
    {
        final ItemStack stack = new ItemStack(item, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    // ------------------------------------------------------------------------------------------------------------ blocks and items

    /**
     * A hut is placed from the item the player holds, next to him, into a free block; the item is only used up when the hut is placed.
     */
    static void directPlace(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(4, 1, 4));
        final BlockPos away = pos.offset(40, 0, 0);
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(away, Blocks.AIR.defaultBlockState(), 3);
        stand(player, pos);
        final ItemStack hall = new ItemStack(ModBlocks.blockHutTownHall);
        final var hallState = ModBlocks.blockHutTownHall.defaultBlockState();
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(hallState, pos, hall, PACK));
        helper.assertTrue(level.getBlockState(pos).isAir(), "a hut was placed that the player does not have");

        player.getInventory().add(hall.copy());
        player.getInventory().add(new ItemStack(ModBlocks.blockHutBuilder));
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(Blocks.DIAMOND_BLOCK.defaultBlockState(), pos, hall, PACK));
        helper.assertTrue(level.getBlockState(pos).isAir(), "a block that is no hut was placed: " + level.getBlockState(pos));
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(hallState, pos, new ItemStack(ModBlocks.blockHutBuilder), PACK));
        helper.assertTrue(level.getBlockState(pos).isAir(), "a hut was placed with the item of another one");
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(hallState, away, hall, PACK));
        helper.assertTrue(level.getBlockState(away).isAir(), "a hut was placed out of reach");
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(ModBlocks.blockHutBuilder.defaultBlockState(), pos, new ItemStack(ModBlocks.blockHutBuilder), PACK));
        helper.assertTrue(level.getBlockState(pos).isAir(), "a builder hut was placed outside a colony");
        level.setBlock(pos, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(hallState, pos, hall, PACK));
        helper.assertTrue(level.getBlockState(pos).is(Blocks.GOLD_BLOCK), "a hut replaced a solid block");
        helper.assertTrue(count(player, hall.getItem()) == 1 && count(player, ModBlocks.blockHutBuilder.asItem()) == 1, "a refused placement used up the item");

        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        send(helper, player, DirectPlaceMessage.TYPE, new DirectPlaceMessage(hallState, pos, hall, PACK));
        helper.assertTrue(level.getBlockState(pos).is(ModBlocks.blockHutTownHall), "the town hall was not placed: " + level.getBlockState(pos));
        helper.assertTrue(count(player, hall.getItem()) == 0, "the placed town hall is still in the inventory");
        helper.succeed();
    }

    /**
     * A directly placed hut becomes a building of the colony on a server, where no structure pack is selected: in the pack the player selected, or in the
     * colony's own when the server does not have that one.
     */
    static void directPlaceRegisters(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "direct");
        final BlockPos first = helper.absolutePos(new BlockPos(12, 1, 12));
        final BlockPos second = helper.absolutePos(new BlockPos(20, 1, 12));
        final ItemStack hut = new ItemStack(ModBlocks.blockHutBuilder);
        owner.getInventory().add(hut.copyWithCount(2));
        final var before = StructurePacks.selectedPack;
        StructurePacks.selectedPack = null;
        try
        {
            stand(owner, first);
            send(helper, owner, DirectPlaceMessage.TYPE, directPlaceMessage(first, hut, OTHER_PACK));
            stand(owner, second);
            send(helper, owner, DirectPlaceMessage.TYPE, directPlaceMessage(second, hut, "a pack of the client"));
        }
        finally
        {
            StructurePacks.selectedPack = before;
        }
        helper.assertTrue(count(owner, hut.getItem()) == 0, "the huts were not placed");
        helper.succeedWhen(() -> {
            assertHut(helper, colony, first, OTHER_PACK);
            assertHut(helper, colony, second, PACK);
        });
    }

    /**
     * A hut the pack has no blueprint for can't become a building: the player gets it back.
     */
    static void directPlaceWithoutBlueprint(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "no blueprint");
        final BlockPos pos = helper.absolutePos(new BlockPos(12, 1, 12));
        final ItemStack hut = new ItemStack(ModBlocks.blockHutGateHouse);
        owner.getInventory().add(hut.copy());
        stand(owner, pos);
        send(helper, owner, DirectPlaceMessage.TYPE, new DirectPlaceMessage(ModBlocks.blockHutGateHouse.defaultBlockState(), pos, hut, PACK_WITHOUT_GATEHOUSE));
        helper.assertTrue(count(owner, hut.getItem()) == 0 && level.getBlockState(pos).is(ModBlocks.blockHutGateHouse), "fixture: the hut was not placed");
        helper.succeedWhen(() -> {
            helper.assertTrue(level.getBlockState(pos).isAir(), "the hut still stands there");
            helper.assertTrue(count(owner, hut.getItem()) == 1, "the player has " + count(owner, hut.getItem()) + " huts");
            helper.assertTrue(colony.getServerBuildingManager().getBuilding(pos) == null, "the colony has a building without a blueprint");
        });
    }

    private static DirectPlaceMessage directPlaceMessage(final BlockPos pos, final ItemStack hut, final String pack)
    {
        return new DirectPlaceMessage(ModBlocks.blockHutBuilder.defaultBlockState(), pos, hut, pack);
    }

    private static void assertHut(final GameTestHelper helper, final IColony colony, final BlockPos pos, final String pack)
    {
        final IBuilding building = colony.getServerBuildingManager().getBuilding(pos);
        helper.assertTrue(building != null, "the hut is no building of the colony");
        helper.assertTrue(pack.equals(building.getStructurePack()), "the hut is of the pack " + building.getStructurePack() + ", not " + pack);
        helper.assertTrue(building.getBlueprintPath().endsWith("1.blueprint"), "the blueprint is " + building.getBlueprintPath());
    }

    /**
     * The pick up button is for a town hall that founded no colony yet, next to the player.
     */
    static void pickupBlock(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final BlockPos pos = helper.absolutePos(new BlockPos(4, 1, 4));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        stand(player, pos);
        level.setBlock(pos, Blocks.DIAMOND_BLOCK.defaultBlockState(), 3);
        send(helper, player, PickupBlockMessage.TYPE, new PickupBlockMessage(pos));
        helper.assertTrue(level.getBlockState(pos).is(Blocks.DIAMOND_BLOCK) && count(player, Items.DIAMOND_BLOCK) == 0, "a block that is no town hall was picked up");

        final Item hall = ModBlocks.blockHutTownHall.asItem();
        level.setBlock(pos, ModBlocks.blockHutTownHall.defaultBlockState(), 3);
        player.teleportTo(pos.getX() + 40.5, pos.getY(), pos.getZ() + 0.5);
        send(helper, player, PickupBlockMessage.TYPE, new PickupBlockMessage(pos));
        helper.assertTrue(level.getBlockState(pos).is(ModBlocks.blockHutTownHall) && count(player, hall) == 0, "a town hall out of reach was picked up");

        stand(player, pos);
        send(helper, player, PickupBlockMessage.TYPE, new PickupBlockMessage(pos));
        helper.assertTrue(level.getBlockState(pos).isAir() && count(player, hall) == 1, "the town hall was not picked up");
        helper.succeed();
    }

    /**
     * A building hands out its own tool and the permission scepter, nothing else.
     */
    static void giveTool(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "tools");
        final IBuilding hall = colony.getServerBuildingManager().getTownHall();
        final IBuilding forester = hut(helper, colony, ModBlocks.blockHutLumberjack, 8, "fundamentals/forester1.blueprint");
        final IBuilding tower = hut(helper, colony, ModBlocks.blockHutGuardTower, 14, "military/guardtower1.blueprint");
        final IBuilding bees = hut(helper, colony, ModBlocks.blockHutBeekeeper, 20, "agriculture/husbandry/beekeeper1.blueprint");

        final Consumer<IBuilding> diamond = b -> send(helper, owner, GiveToolMessage.TYPE, buf -> { buildingHead(buf, b); Utils.serializeCodecMess(buf, new ItemStack(Items.DIAMOND_BLOCK)); });
        diamond.accept(hall);
        diamond.accept(forester);
        helper.assertTrue(count(owner, Items.DIAMOND_BLOCK) == 0, "a building handed out something that is not its tool");
        send(helper, owner, GiveToolMessage.TYPE, buf -> { buildingHead(buf, hall); Utils.serializeCodecMess(buf, new ItemStack(ModItems.scepterLumberjack)); });
        helper.assertTrue(count(owner, ModItems.scepterLumberjack) == 0, "the town hall handed out the forester's tool");

        final Map<IBuilding, Item> tools = Map.of(hall, ModItems.permTool, forester, ModItems.scepterLumberjack, tower, ModItems.scepterGuard, bees, ModItems.scepterBeekeeper);
        tools.forEach((building, tool) -> {
            send(helper, owner, GiveToolMessage.TYPE, buf -> { buildingHead(buf, building); Utils.serializeCodecMess(buf, new ItemStack(tool)); });
            helper.assertTrue(count(owner, tool) == 1, building.getSchematicName() + " did not hand out " + tool);
        });
        helper.succeed();
    }

    /**
     * The stack that goes into the hut is the player's own, whatever the window asked for.
     */
    static void transferToBuilding(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "transfer");
        final IBuilding builder = hut(helper, colony, ModBlocks.blockHutBuilder, 8, "fundamentals/builder1.blueprint");
        final var asks = new Object()
        {
            void transfer(final ItemStack stack, final int quantity)
            {
                send(helper, owner, TransferItemsRequestMessage.TYPE, buf -> {
                    buildingHead(buf, builder);
                    Utils.serializeCodecMess(buf, stack);
                    buf.writeInt(quantity);
                    buf.writeBoolean(false);
                });
            }
        };

        // the window names a stack the player does not have in that form: his plain one is moved
        owner.getInventory().add(new ItemStack(Items.COBBLESTONE, 10));
        asks.transfer(named(Items.COBBLESTONE, 1, "asked for"), 4);
        helper.assertTrue(inBuilding(builder, s -> s.is(Items.COBBLESTONE) && s.has(DataComponents.CUSTOM_NAME)) == 0, "the hut got the stack of the message");
        helper.assertTrue(inBuilding(builder, s -> s.is(Items.COBBLESTONE)) == 4 && count(owner, Items.COBBLESTONE) == 6, "4 cobblestone were not moved");

        // the window asks for a plain stack, the player holds a renamed one
        owner.getInventory().add(named(Items.DIRT, 5, "mine"));
        asks.transfer(new ItemStack(Items.DIRT), 5);
        helper.assertTrue(inBuilding(builder, s -> s.is(Items.DIRT) && s.has(DataComponents.CUSTOM_NAME)) == 5 && count(owner, Items.DIRT) == 0, "the renamed dirt was not moved as it is");

        // more than he has, over several slots
        owner.getInventory().add(new ItemStack(Items.SAND, 64));
        owner.getInventory().add(new ItemStack(Items.SAND, 20));
        asks.transfer(new ItemStack(Items.SAND), 1000);
        helper.assertTrue(inBuilding(builder, s -> s.is(Items.SAND)) == 84 && count(owner, Items.SAND) == 0, "the hut did not get all 84 sand");

        // a full hut takes what fits, the player keeps the rest
        final var inventory = builder.getTileEntity().getInventory();
        for (int slot = 0; slot < inventory.getSlots(); slot++)
        {
            inventory.setStackInSlot(slot, new ItemStack(Items.STONE, slot == 0 ? 60 : 64));
        }
        owner.getInventory().add(new ItemStack(Items.STONE, 10));
        asks.transfer(new ItemStack(Items.STONE), 10);
        helper.assertTrue(inventory.getStackInSlot(0).getCount() == 64 && count(owner, Items.STONE) == 6, "a full hut: " + inventory.getStackInSlot(0) + ", kept " + count(owner, Items.STONE));
        helper.succeed();
    }

    /**
     * The same for a citizen's inventory.
     */
    static void transferToCitizen(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "citizen transfer");
        final ICitizenData citizen = spawn(helper, colony, new BlockPos(6, 1, 6));
        final var inventory = citizen.getEntity().get().getInventoryCitizen();
        final var asks = new Object()
        {
            void transfer(final ItemStack stack, final int quantity)
            {
                send(helper, owner, TransferItemsToCitizenRequestMessage.TYPE, buf -> {
                    colonyHead(buf, colony);
                    buf.writeInt(citizen.getId());
                    Utils.serializeCodecMess(buf, stack);
                    buf.writeInt(quantity);
                });
            }

            int has(final Predicate<ItemStack> predicate)
            {
                return InventoryUtils.getItemCountInItemHandler(inventory, predicate);
            }
        };

        owner.getInventory().add(new ItemStack(Items.COBBLESTONE, 10));
        asks.transfer(named(Items.COBBLESTONE, 1, "asked for"), 4);
        helper.assertTrue(asks.has(s -> s.is(Items.COBBLESTONE) && s.has(DataComponents.CUSTOM_NAME)) == 0, "the citizen got the stack of the message");
        helper.assertTrue(asks.has(s -> s.is(Items.COBBLESTONE)) == 4 && count(owner, Items.COBBLESTONE) == 6, "4 cobblestone were not moved");

        owner.getInventory().add(named(Items.DIRT, 5, "mine"));
        asks.transfer(new ItemStack(Items.DIRT), 5);
        helper.assertTrue(asks.has(s -> s.is(Items.DIRT) && s.has(DataComponents.CUSTOM_NAME)) == 5 && count(owner, Items.DIRT) == 0, "the renamed dirt was not moved as it is");

        // a full citizen takes what fits
        for (int slot = 0; slot < inventory.getSlots(); slot++)
        {
            inventory.setStackInSlot(slot, new ItemStack(Items.STONE, slot == 0 ? 60 : 64));
        }
        owner.getInventory().add(new ItemStack(Items.STONE, 10));
        asks.transfer(new ItemStack(Items.STONE), 10);
        helper.assertTrue(inventory.getStackInSlot(0).getCount() == 64 && count(owner, Items.STONE) == 6, "a full citizen: " + inventory.getStackInSlot(0) + ", kept " + count(owner, Items.STONE));
        helper.succeed();
    }

    private static ICitizenData spawn(final GameTestHelper helper, final IColony colony, final BlockPos rel)
    {
        final ICitizenData citizen = colony.getCitizenManager().spawnOrCreateCivilian(null, helper.getLevel(), List.of(helper.absolutePos(rel)), true);
        helper.assertTrue(citizen != null && citizen.getEntity().isPresent(), "no citizen in " + colony.getName());
        citizen.getEntity().get().setNoAi(true);
        return citizen;
    }

    // ------------------------------------------------------------------------------------------------------------ recipes

    private static AbstractCraftingBuildingModule module(final IBuilding building, final int id)
    {
        return (AbstractCraftingBuildingModule) building.getModule(id);
    }

    private static void teach(final GameTestHelper helper, final ServerPlayer player, final IBuilding building, final int module, final IRecipeStorage recipe, final boolean remove)
    {
        send(helper, player, AddRemoveRecipeMessage.TYPE, buf -> {
            buildingHead(buf, building);
            StandardFactoryController.getInstance().serialize(buf, recipe);
            buf.writeBoolean(remove);
            buf.writeInt(module);
        });
    }

    private static void openTeaching(final GameTestHelper helper, final ServerPlayer player, final IBuilding building, final int module)
    {
        send(helper, player, OpenCraftingGUIMessage.TYPE, buf -> { buildingHead(buf, building); buf.writeInt(module); });
    }

    private static void fill(final GameTestHelper helper, final ServerPlayer player, final Map<Integer, ItemStack> stacks, final boolean complete)
    {
        send(helper, player, TransferRecipeCraftingTeachingMessage.TYPE, new TransferRecipeCraftingTeachingMessage(stacks, complete));
    }

    private static List<IRecipeStorage> taught(final IBuilding building, final int module)
    {
        final List<IRecipeStorage> out = new ArrayList<>();
        for (final IToken<?> token : module(building, module).getRecipes())
        {
            final IRecipeStorage storage = IColonyManager.getInstance().getRecipeManager().getRecipe(token);
            if (storage != null && storage.getRecipeSource() == null)
            {
                out.add(storage);
            }
        }
        return out;
    }

    /**
     * What the crafting window sends for the given grid.
     */
    private static RecipeStorage gridRecipe(final List<ItemStack> grid, final ItemStack output)
    {
        final List<ItemStorage> inputs = new ArrayList<>();
        grid.forEach(stack -> inputs.add(new ItemStorage(stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1))));
        return RecipeStorage.builder().withInputs(inputs).withPrimaryOutput(output).withSecondaryOutputs(List.of()).withGridSize(grid.size() == 9 ? 3 : 2).withIntermediate(Blocks.AIR).build();
    }

    /**
     * A crafting recipe is taught as the open teaching window shows it.
     */
    static void teachCrafting(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "crafting");
        final IBuilding builder = hut(helper, colony, ModBlocks.blockHutBuilder, 8, "fundamentals/builder1.blueprint");
        final IBuilding mason = hut(helper, colony, ModBlocks.blockHutStonemason, 14, "craftsmanship/masonry/stonemason1.blueprint");
        final int id = BuildingModules.BUILDER_CRAFT.getRuntimeID();
        final List<ItemStack> log = List.of(new ItemStack(Items.OAK_LOG), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        final ItemStack planks = new ItemStack(Items.OAK_PLANKS, 4);

        teach(helper, owner, builder, id, gridRecipe(log, planks), false);
        helper.assertTrue(taught(builder, id).isEmpty(), "a recipe was taught without the teaching window");

        openTeaching(helper, owner, builder, id);
        helper.assertTrue(owner.containerMenu instanceof ContainerCrafting, "no crafting window: " + owner.containerMenu);
        teach(helper, owner, builder, id, gridRecipe(List.of(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY), new ItemStack(Items.DIAMOND)), false);
        helper.assertTrue(taught(builder, id).isEmpty(), "a recipe without ingredients was taught");
        fill(helper, owner, Map.of(0, new ItemStack(Items.OAK_LOG)), false);
        teach(helper, owner, builder, id, gridRecipe(log, new ItemStack(Items.DIAMOND_BLOCK)), false);
        teach(helper, owner, builder, id, gridRecipe(log, planks.copyWithCount(64)), false);
        teach(helper, owner, builder, id, gridRecipe(List.of(new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY), planks), false);
        helper.assertTrue(taught(builder, id).isEmpty(), "a recipe was taught that the window does not show: " + taught(builder, id));
        teach(helper, owner, mason, BuildingModules.STONEMASON_CRAFT.getRuntimeID(), gridRecipe(log, planks), false);
        helper.assertTrue(taught(mason, BuildingModules.STONEMASON_CRAFT.getRuntimeID()).isEmpty(), "a recipe was taught to another building than the window's");

        // what the window shows is taught; what it cannot show (loot, tool, source) is not taken over
        final RecipeStorage shown = RecipeStorage.builder(gridRecipe(log, planks))
          .withLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.END_CITY_TREASURE)
          .withSecondaryOutputs(List.of(new ItemStack(Items.DIAMOND)))
          .build();
        teach(helper, owner, builder, id, shown, false);
        List<IRecipeStorage> taught = taught(builder, id);
        helper.assertTrue(taught.size() == 1 && ItemStack.matches(taught.getFirst().getPrimaryOutput(), planks), "the planks were not taught: " + taught);
        helper.assertTrue(taught.getFirst().getLootTable() == null && taught.getFirst().getSecondaryOutputs().isEmpty(), "more was taught than the window shows");

        // the bottles of a honey block come back
        final ItemStack honey = new ItemStack(Items.HONEY_BOTTLE);
        fill(helper, owner, Map.of(0, honey, 1, honey, 3, honey, 4, honey), false);
        teach(helper, owner, builder, id, gridRecipe(List.of(honey, honey, honey, honey), new ItemStack(Items.HONEY_BLOCK)), false);
        taught = taught(builder, id);
        helper.assertTrue(taught.size() == 2 && taught.get(1).getSecondaryOutputs().stream().mapToInt(ItemStack::getCount).sum() == 4, "the honey block was not taught with its bottles: " + taught);

        // removing needs no window
        owner.closeContainer();
        teach(helper, owner, builder, id, taught.getFirst(), true);
        helper.assertTrue(taught(builder, id).size() == 1, "the recipe was not removed");

        // a 3x3 window
        final int stoneId = BuildingModules.STONEMASON_CRAFT.getRuntimeID();
        openTeaching(helper, owner, mason, stoneId);
        final boolean complete = ((ContainerCrafting) owner.containerMenu).isComplete();
        helper.assertTrue(complete, "the stonemason's window is not 3x3");
        final List<ItemStack> stairs = new ArrayList<>();
        final Map<Integer, ItemStack> grid = new HashMap<>();
        for (int i = 0; i < 9; i++)
        {
            final ItemStack stack = i == 1 || i == 2 || i == 5 ? ItemStack.EMPTY : new ItemStack(Items.STONE_BRICKS);
            stairs.add(stack);
            grid.put(i, stack);
        }
        fill(helper, owner, grid, true);
        teach(helper, owner, mason, stoneId, gridRecipe(stairs, new ItemStack(Items.STONE_BRICK_STAIRS, 4)), false);
        helper.assertTrue(taught(mason, stoneId).size() == 1, "the stairs were not taught: " + ((ContainerCrafting) owner.containerMenu).craftResult.getItem(0));
        helper.succeed();
    }

    /**
     * A smelting recipe is taught as the open teaching window shows it.
     */
    static void teachSmelting(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "smelting");
        final IBuilding glass = hut(helper, colony, ModBlocks.blockHutGlassblower, 8, "craftsmanship/luxury/glassblower1.blueprint");
        final int id = BuildingModules.GLASSBLOWER_SMELTING.getRuntimeID();
        final java.util.function.BiFunction<ItemStack, ItemStack, RecipeStorage> recipe = (in, out) ->
          RecipeStorage.builder().withInputs(List.of(new ItemStorage(in))).withPrimaryOutput(out).withGridSize(1).withIntermediate(Blocks.FURNACE).build();

        teach(helper, owner, glass, id, recipe.apply(new ItemStack(Items.SAND), new ItemStack(Items.GLASS)), false);
        helper.assertTrue(taught(glass, id).isEmpty(), "a recipe was taught without the teaching window");
        openTeaching(helper, owner, glass, id);
        helper.assertTrue(owner.containerMenu instanceof ContainerCraftingFurnace, "no furnace window: " + owner.containerMenu);
        fill(helper, owner, Map.of(0, new ItemStack(Items.SAND)), false);
        teach(helper, owner, glass, id, recipe.apply(new ItemStack(Items.SAND), new ItemStack(Items.DIAMOND_BLOCK)), false);
        helper.assertTrue(taught(glass, id).isEmpty(), "a recipe was taught that the window does not show");
        teach(helper, owner, glass, id, recipe.apply(new ItemStack(Items.SAND), new ItemStack(Items.GLASS)), false);
        helper.assertTrue(taught(glass, id).size() == 1 && taught(glass, id).getFirst().getPrimaryOutput().is(Items.GLASS), "glass was not taught");
        helper.succeed();
    }

    /**
     * A brewing recipe is taught as the open teaching window shows it.
     */
    static void teachBrewing(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "brewing");
        final IBuilding alchemist = hut(helper, colony, ModBlocks.blockHutAlchemist, 8, "craftsmanship/luxury/alchemist1.blueprint");
        final int id = BuildingModules.ALCHEMIST_BREW.getRuntimeID();
        final ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        final ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD);
        final ItemStack healing = PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING);
        final java.util.function.Function<ItemStack, RecipeStorage> recipe = out -> RecipeStorage.builder()
          .withInputs(List.of(new ItemStorage(water, 3, false), new ItemStorage(new ItemStack(Items.NETHER_WART))))
          .withPrimaryOutput(out.copyWithCount(3)).withGridSize(1).withIntermediate(Blocks.BREWING_STAND).build();

        teach(helper, owner, alchemist, id, recipe.apply(awkward), false);
        helper.assertTrue(taught(alchemist, id).isEmpty(), "a recipe was taught without the teaching window");
        openTeaching(helper, owner, alchemist, id);
        helper.assertTrue(owner.containerMenu instanceof ContainerCraftingBrewingstand, "no brewing window: " + owner.containerMenu);
        fill(helper, owner, Map.of(0, new ItemStack(Items.NETHER_WART), 1, water), false);
        teach(helper, owner, alchemist, id, recipe.apply(healing), false);
        helper.assertTrue(taught(alchemist, id).isEmpty(), "a recipe was taught that the window does not show");
        teach(helper, owner, alchemist, id, recipe.apply(awkward), false);
        helper.assertTrue(taught(alchemist, id).size() == 1 && ItemStack.matches(taught(alchemist, id).getFirst().getPrimaryOutput(), awkward.copyWithCount(3)), "the potion was not taught");
        helper.succeed();
    }

    /**
     * An Architect's Cutter recipe has the outputs the cutter makes of its ingredients.
     */
    static void teachCutter(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "cutter");
        final IBuilding mason = hut(helper, colony, ModBlocks.blockHutStonemason, 8, "craftsmanship/masonry/stonemason1.blueprint");
        final int id = BuildingModules.STONEMASON_DO_CRAFT.getRuntimeID();
        // as the window does it: every recipe of the chosen materials that uses all of them
        final ItemStack material = new ItemStack(Items.STONE_BRICKS);
        final SimpleContainer chosen = new SimpleContainer(MateriallyTexturedBlockManager.getInstance().getMaxTexturableComponentCount());
        chosen.setItem(0, material.copy());
        chosen.setItem(1, material.copy());
        final List<ItemStack> outputs = level.recipeAccess().recipeMap()
          .getRecipesFor(ModRecipeTypes.ARCHITECTS_CUTTER.get(), new ArchitectsCutterRecipeInput(chosen), level)
          .map(RecipeHolder::value)
          .map(r -> r.assemble(new ArchitectsCutterRecipeInput(chosen)))
          .filter(s -> s.getItem() instanceof net.minecraft.world.item.BlockItem item && item.getBlock() instanceof IMateriallyTexturedBlock block && block.getComponents().size() == 2)
          .toList();
        helper.assertTrue(outputs.size() > 2, "the cutter makes nothing of stone bricks: " + outputs);
        final List<ItemStorage> inputs = List.of(new ItemStorage(material.copy()), new ItemStorage(material.copy()));
        final java.util.function.BiFunction<ItemStack, List<ItemStack>, RecipeStorage> recipe = (primary, others) -> RecipeStorage.builder()
          .withInputs(inputs).withPrimaryOutput(primary).withAlternateOutputs(others).withGridSize(3)
          .withRecipeType(com.minecolonies.api.crafting.ModRecipeTypes.MULTI_OUTPUT_ID).build();
        final List<ItemStack> others = outputs.subList(1, outputs.size());

        teach(helper, owner, mason, id, recipe.apply(outputs.getFirst().copyWithCount(64), others), false);
        final List<ItemStack> wrong = new ArrayList<>(others);
        wrong.add(new ItemStack(Items.DIAMOND_BLOCK));
        teach(helper, owner, mason, id, recipe.apply(outputs.getFirst(), wrong), false);
        teach(helper, owner, mason, id, RecipeStorage.builder(recipe.apply(outputs.getFirst(), others)).withInputs(List.of(new ItemStorage(material.copy()))).build(), false);
        teach(helper, owner, mason, id, RecipeStorage.builder(recipe.apply(outputs.getFirst(), others)).withInputs(List.of()).build(), false);
        helper.assertTrue(taught(mason, id).isEmpty(), "a recipe was taught that the cutter does not make: " + taught(mason, id).size());

        teach(helper, owner, mason, id, recipe.apply(outputs.getFirst(), others), false);
        final List<IRecipeStorage> taught = taught(mason, id);
        helper.assertTrue(taught.size() == 1 && ItemStack.matches(taught.getFirst().getPrimaryOutput(), outputs.getFirst()) && taught.getFirst().getAlternateOutputs().size() == others.size(),
          "the cutter recipe was not taught: " + taught.size());
        teach(helper, owner, mason, id, taught.getFirst(), true);
        helper.assertTrue(taught(mason, id).isEmpty(), "the cutter recipe was not removed");
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------ inventories

    /**
     * The inventory buttons of a colony open that colony's inventories, from any distance, and no others.
     */
    static void openInventory(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer other = makeConnectedSurvivalPlayer(helper);
        final IColony mine = found(helper, owner, 2, "mine");
        final IColony theirs = found(helper, other, FAR, "theirs");
        final BlockPos myRack = helper.absolutePos(new BlockPos(4, 1, 8));
        final BlockPos theirRack = helper.absolutePos(new BlockPos(FAR + 2, 1, 8));
        level.setBlock(myRack, ModBlocks.blockRack.defaultBlockState(), 3);
        level.setBlock(theirRack, ModBlocks.blockRack.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockEntity(theirRack) instanceof TileEntityRack, "no rack");
        final int myCitizen = spawn(helper, mine, new BlockPos(6, 1, 6)).getEntity().get().getId();
        final int theirCitizen = spawn(helper, theirs, new BlockPos(8, 1, 6)).getEntity().get().getId();
        final var asks = new Object()
        {
            void rack(final BlockPos pos)
            {
                owner.closeContainer();
                send(helper, owner, OpenInventoryMessage.TYPE, buf -> { colonyHead(buf, mine); buf.writeInt(1); buf.writeUtf(""); buf.writeBlockPos(pos); });
            }

            void entity(final int id)
            {
                owner.closeContainer();
                send(helper, owner, OpenInventoryMessage.TYPE, buf -> { colonyHead(buf, mine); buf.writeInt(0); buf.writeUtf("Name"); buf.writeInt(id); });
            }
        };

        asks.rack(theirRack);
        helper.assertTrue(owner.containerMenu == owner.inventoryMenu, "a rack of another colony was opened: " + owner.containerMenu);
        asks.entity(theirCitizen);
        helper.assertTrue(owner.containerMenu == owner.inventoryMenu, "the inventory of another colony's citizen was opened: " + owner.containerMenu);
        asks.entity(owner.getId());
        helper.assertTrue(owner.containerMenu == owner.inventoryMenu, "an entity that is no citizen was opened");

        // the colony map opens them from afar
        owner.teleportTo(myRack.getX() + 60.5, myRack.getY(), myRack.getZ() + 0.5);
        asks.rack(myRack);
        helper.assertTrue(owner.containerMenu instanceof ContainerRack, "the own rack was not opened: " + owner.containerMenu);
        asks.rack(mine.getServerBuildingManager().getTownHall().getPosition());
        helper.assertTrue(owner.containerMenu != owner.inventoryMenu, "the town hall inventory was not opened");
        asks.entity(myCitizen);
        helper.assertTrue(owner.containerMenu instanceof ContainerCitizenInventory, "the own citizen's inventory was not opened: " + owner.containerMenu);
        owner.closeContainer();
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------ supplies, fields, travel

    /**
     * Supplies are placed with the supply item, from a supply blueprint, where the window would allow them.
     */
    static void supplies(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final String path = "decorations/supplies/supplycamp.blueprint";
        final Blueprint camp = StructurePacks.getBlueprint(PACK, path);
        helper.assertTrue(camp != null, "no supply camp blueprint");
        final int ground = BlueprintTagUtils.getNumberOfGroundLevels(camp, 1) - 1;
        final BlockPos corner = helper.absolutePos(new BlockPos(0, 1, 0));
        for (int x = 0; x < camp.getSizeX(); x++)
        {
            for (int z = 0; z < camp.getSizeZ(); z++)
            {
                for (int y = -1; y <= camp.getSizeY(); y++)
                {
                    level.setBlock(corner.offset(x, y, z), y < 0 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        final var pack = StructurePacks.getStructurePack(PACK);
        helper.assertTrue(pack.getSubPath(camp.getFilePath().resolve(camp.getFileName() + ".blueprint")).equals(path), "the window sends another path than " + path);
        // the ground level of the camp lies in the stone
        final BlockPos pos = corner.offset(0, -1 - ground, 0).offset(camp.getPrimaryBlockOffset());
        stand(player, pos.above(2));
        final PlacementSettings settings = new PlacementSettings(Mirror.NONE, Rotation.NONE);
        final var asks = new Object()
        {
            void place(final String from, final BlockPos at)
            {
                new SuppliesHandler().handle(camp, PACK, from, false, level, player, at, settings);
            }
        };

        player.getInventory().add(new ItemStack(Items.DIRT));
        asks.place("fundamentals/townhall1.blueprint", pos);
        helper.assertTrue(count(player, Items.DIRT) == 1, "a blueprint that is no supply blueprint was placed for dirt");
        asks.place("decorations/supplies/nethership.blueprint", pos);
        asks.place(path, pos);
        helper.assertTrue(count(player, Items.DIRT) == 1, "supplies were placed for dirt");
        player.getInventory().add(new ItemStack(ModItems.supplyCamp));
        asks.place(path, pos.above(40));
        helper.assertTrue(count(player, ModItems.supplyCamp) == 1, "a camp was placed in the air");
        asks.place("decorations/supplies/supplyship.blueprint", pos);
        helper.assertTrue(count(player, ModItems.supplyCamp) == 1, "a ship was placed for a camp");
        asks.place(path, pos);
        helper.assertTrue(count(player, ModItems.supplyCamp) == 0, "the camp was not placed on flat ground");
        helper.succeed();
    }

    /**
     * The field window changes a colony's field only for those who may use blocks there.
     */
    static void fieldSize(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer stranger = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer friend = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "field");
        colony.getPermissions().addPlayer(friend.getUUID(), "friend", colony.getPermissions().getRankFriend());
        final BlockPos pos = helper.absolutePos(new BlockPos(10, 1, 10));
        level.setBlock(pos, ModBlocks.blockScarecrow.defaultBlockState(), 3);
        final TileEntityScarecrow field = (TileEntityScarecrow) level.getBlockEntity(pos);
        final int side = Direction.NORTH.get2DDataValue();
        final int before = field.getFieldSize()[side];
        stand(stranger, pos);
        stand(friend, pos);
        send(helper, stranger, FarmFieldPlotResizeMessage.TYPE, new FarmFieldPlotResizeMessage(1, Direction.NORTH, pos));
        helper.assertTrue(field.getFieldSize()[side] == before, "a stranger resized the field");
        owner.teleportTo(pos.getX() + 60.5, pos.getY(), pos.getZ() + 0.5);
        send(helper, owner, FarmFieldPlotResizeMessage.TYPE, new FarmFieldPlotResizeMessage(1, Direction.NORTH, pos));
        helper.assertTrue(field.getFieldSize()[side] == before, "a field out of reach was resized");
        stand(owner, pos);
        send(helper, owner, FarmFieldPlotResizeMessage.TYPE, new FarmFieldPlotResizeMessage(1, Direction.NORTH, pos));
        helper.assertTrue(field.getFieldSize()[side] == 1, "the owner could not resize the field");
        send(helper, friend, FarmFieldPlotResizeMessage.TYPE, new FarmFieldPlotResizeMessage(2, Direction.NORTH, pos));
        helper.assertTrue(field.getFieldSize()[side] == 2, "a friend of the colony could not resize the field");

        // a scarecrow outside any colony belongs to nobody
        final BlockPos wild = helper.absolutePos(new BlockPos(FAR + FAR, 1, 10));
        level.setBlock(wild, ModBlocks.blockScarecrow.defaultBlockState(), 3);
        stand(stranger, wild);
        send(helper, stranger, FarmFieldPlotResizeMessage.TYPE, new FarmFieldPlotResizeMessage(1, Direction.NORTH, wild));
        helper.assertTrue(((TileEntityScarecrow) level.getBlockEntity(wild)).getFieldSize()[side] == 1, "a field outside a colony could not be resized");
        helper.succeed();
    }

    private static void travel(final GameTestHelper helper, final ServerPlayer player, final IColony from, final IColony to, final BlockPos pos)
    {
        MinecoloniesGameTests.drainChat(player);
        send(helper, player, TeleportToColonyMessage.TYPE, new TeleportToColonyMessage(to.getDimension(), to.getID(), pos, from.getID()));
    }

    private static boolean near(final ServerPlayer player, final BlockPos pos)
    {
        return player.blockPosition().closerThan(pos, 12);
    }

    private static void connect(final IColony of, final IColony to, final BlockPos pos)
    {
        of.getConnectionManager().getDirectlyConnectedColonies().put(to.getID(), new ColonyConnection(to.getID(), to.getName(), pos, DiplomacyStatus.ALLIES));
    }

    /**
     * Travel ends at a gatehouse of the colony travelled to; without one there is no travel, and the player is told.
     */
    static void travelTarget(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony a = found(helper, owner, 2, "travel A");
        final IColony b = found(helper, makeConnectedSurvivalPlayer(helper), FAR, "travel B");
        final IColony c = found(helper, makeConnectedSurvivalPlayer(helper), 2 * FAR, "travel C");
        final BlockPos gateA = hut(helper, a, ModBlocks.blockHutGateHouse, 12, "military/gatehouse1.blueprint").getPosition();
        final BlockPos gateB = hut(helper, b, ModBlocks.blockHutGateHouse, FAR + 12, "military/gatehouse1.blueprint").getPosition();
        final IBuilding gateC = hut(helper, c, ModBlocks.blockHutGateHouse, 2 * FAR + 12, "military/gatehouse1.blueprint");
        connect(a, b, gateB);
        // a colony behind an ally is listed with the gatehouse of that ally
        a.getConnectionManager().getIndirectlyConnectedColonies().put(c.getID(), new ColonyConnection(c.getID(), c.getName(), gateB, DiplomacyStatus.ALLIES));

        stand(owner, gateA);
        travel(helper, owner, a, b, gateB.offset(0, 0, 20));
        helper.assertTrue(near(owner, gateA), "travelled to a place that is no gatehouse: " + owner.blockPosition());
        helper.assertTrue(!MinecoloniesGameTests.drainChat(owner).isEmpty(), "the player was not told why");
        travel(helper, owner, a, b, a.getServerBuildingManager().getTownHall().getPosition());
        travel(helper, owner, a, b, gateA);
        travel(helper, owner, a, b, gateC.getPosition());
        helper.assertTrue(near(owner, gateA), "travelled to another colony's gatehouse: " + owner.blockPosition());

        travel(helper, owner, a, b, gateB);
        helper.assertTrue(near(owner, gateB), "did not arrive at the gatehouse of B: " + owner.blockPosition());
        stand(owner, gateA);
        travel(helper, owner, a, c, gateB);
        helper.assertTrue(near(owner, gateC.getPosition()), "did not arrive at the gatehouse of C, the ally of an ally: " + owner.blockPosition());

        stand(owner, gateA);
        helper.getLevel().removeBlock(gateC.getPosition(), false);
        gateC.destroy();
        travel(helper, owner, a, c, gateB);
        helper.assertTrue(near(owner, gateA), "travelled to a colony without a gatehouse: " + owner.blockPosition());
        helper.succeed();
    }

    /**
     * A player from outside the colony pays for the distance between the gatehouses, whatever the message says; a member travels free.
     */
    static void travelCost(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final ServerPlayer visitor = makeConnectedSurvivalPlayer(helper);
        final IColony a = found(helper, owner, 2, "cost A");
        final IColony b = found(helper, visitor, 2 * FAR, "cost B");
        final BlockPos gateA = hut(helper, a, ModBlocks.blockHutGateHouse, 12, "military/gatehouse1.blueprint").getPosition();
        final BlockPos gateB = hut(helper, b, ModBlocks.blockHutGateHouse, 2 * FAR + 12, "military/gatehouse1.blueprint").getPosition();
        connect(a, b, gateB);
        final int cost = 2 * FAR / 125;

        // the visitor is a member of B only
        stand(visitor, gateA);
        visitor.getInventory().add(new ItemStack(Items.GOLD_NUGGET, cost - 1));
        travel(helper, visitor, a, b, gateB);
        helper.assertTrue(near(visitor, gateA) && count(visitor, Items.GOLD_NUGGET) == cost - 1, "travelled without paying: " + visitor.blockPosition());
        helper.assertTrue(told(visitor, NO_NUGGETS), "the player was not told that he lacks nuggets");
        visitor.getInventory().add(new ItemStack(Items.GOLD_NUGGET, 5));
        travel(helper, visitor, a, b, gateB);
        helper.assertTrue(near(visitor, gateB) && count(visitor, Items.GOLD_NUGGET) == 4, "the paid travel: at " + visitor.blockPosition() + " with " + count(visitor, Items.GOLD_NUGGET));

        stand(owner, gateA);
        travel(helper, owner, a, b, gateB);
        helper.assertTrue(near(owner, gateB), "a member of the colony did not travel free: " + owner.blockPosition());
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------ decoding

    /**
     * The size of a list is only a promise of the sender: a negative one is refused, a large one reserves no memory, and the server does not read a colony list.
     */
    static void listSizes(final GameTestHelper helper)
    {
        final int[] reserved = {0};
        for (final int size : new int[] {-1, Integer.MAX_VALUE})
        {
            final FriendlyByteBuf list = new FriendlyByteBuf(Unpooled.buffer());
            list.writeVarInt(size);
            try
            {
                BufUtils.readCollection(list, capacity -> { reserved[0] = Math.max(reserved[0], capacity); return new ArrayList<Integer>(); }, FriendlyByteBuf::readInt);
                helper.assertTrue(false, "a list of size " + size + " was read");
            }
            catch (final DecoderException | IndexOutOfBoundsException e)
            {
                helper.assertTrue(size > 0 || e instanceof DecoderException, "size " + size + ": " + e);
            }
            finally
            {
                list.release();
            }
        }
        helper.assertTrue(reserved[0] <= 65536, "room for " + reserved[0] + " elements was reserved");
        final FriendlyByteBuf map = new FriendlyByteBuf(Unpooled.buffer());
        map.writeVarInt(-1);
        try
        {
            BufUtils.readMap(map, FriendlyByteBuf::readInt, FriendlyByteBuf::readInt);
            helper.assertTrue(false, "a map of size -1 was read");
        }
        catch (final DecoderException e)
        {
            // refused
        }
        finally
        {
            map.release();
        }

        // what was written comes back
        final FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        final Map<Integer, String> written = Map.of(1, "a", 2, "b");
        BufUtils.writeCollection(buf, List.of(3, 4, 5), FriendlyByteBuf::writeInt);
        BufUtils.writeMap(buf, written, FriendlyByteBuf::writeInt, FriendlyByteBuf::writeUtf);
        helper.assertTrue(BufUtils.readList(buf, FriendlyByteBuf::readInt).equals(List.of(3, 4, 5)) && BufUtils.readMap(buf, FriendlyByteBuf::readInt, FriendlyByteBuf::readUtf).equals(written),
          "a list or map changed on the way");
        buf.release();

        final RegistryFriendlyByteBuf request = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        request.writeVarInt(1000);
        ColonyListMessage.TYPE.codec().decode(request);
        helper.assertTrue(request.readableBytes() == 0, "the request was not read to its end");
        request.release();
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------ claims

    private static IChunkClaimData claim(final ServerLevel level, final ChunkPos pos)
    {
        return IColonyManager.getInstance().getClaimData(level.dimension(), pos);
    }

    private static boolean saves(final IColony colony, final ChunkPos chunk)
    {
        final ListTag claims = ((Colony) colony).write(new CompoundTag(), colony.getWorld().registryAccess()).getListOrEmpty(TAG_CLAIM_DATA);
        for (int i = 0; i < claims.size(); i++)
        {
            if (claims.getCompoundOrEmpty(i).getLongOr(TAG_CHUNK_POS, 0) == chunk.pack())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * When a colony is deleted, a chunk that another colony claims too stays claimed and is saved with that colony; a chunk only it claimed is free.
     */
    static void claimsAfterDelete(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final IColony a = found(helper, makeConnectedSurvivalPlayer(helper), 2, "claims A");
        final IColony b = found(helper, makeConnectedSurvivalPlayer(helper), FAR, "claims B");
        final ChunkPos hallA = ChunkPos.containing(a.getCenter());
        final ChunkPos shared = new ChunkPos(hallA.x() + 2, hallA.z());
        final ChunkPos own = new ChunkPos(hallA.x() - 2, hallA.z());
        ChunkDataHelper.tryClaim(level, shared.getWorldPosition(), true, (Colony) b, false);
        helper.assertTrue(claim(level, shared).getStaticClaimColonies().contains(b.getID()) && claim(level, shared).getOwningColony() == a.getID(), "fixture: B shares a chunk of A");
        helper.assertTrue(claim(level, own) != null, "fixture: A claims its chunk");

        IColonyManager.getInstance().deleteColonyByWorld(a.getID(), false, level);
        helper.assertTrue(claim(level, shared) != null && claim(level, shared).getOwningColony() == b.getID(), "the shared chunk is not B's: " + claim(level, shared));
        helper.assertTrue(saves(b, shared), "B does not save its claim on the shared chunk");
        helper.assertTrue(claim(level, own) == null, "a chunk nobody claims any more is still listed");
        helper.assertTrue(saves(b, ChunkPos.containing(b.getCenter())), "B lost its own claim");
        helper.succeed();
    }

    /**
     * The range check looks at every chunk of the range, and loads none.
     */
    static void claimRange(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final IColony a = found(helper, makeConnectedSurvivalPlayer(helper), 6000, "range");
        final BlockPos center = a.getCenter();
        // far from the plots of the other tests: the first corner of the range is free, a later chunk of it is A's
        final BlockPos beside = center.offset(7 * 16, 0, -7 * 16);
        final ChunkPos corner = new ChunkPos((beside.getX() >> 4) - 4, (beside.getZ() >> 4) - 4);
        helper.assertTrue(claim(level, corner) == null, "fixture: the corner is free");
        helper.assertTrue(!ChunkDataHelper.canClaimChunksInRange(level, beside, 4), "a range that overlaps a colony is called free");
        final BlockPos free = center.offset(300 * 16, 0, 300 * 16);
        helper.assertTrue(ChunkDataHelper.canClaimChunksInRange(level, free, 4), "a free range is refused");
        helper.assertTrue(!level.hasChunk(free.getX() >> 4, free.getZ() >> 4), "the check loaded chunks");

        // the claims of a colony that is gone do not count
        ChunkDataHelper.tryClaim(level, center.offset(64 * 16, 0, 0), true, (Colony) a, true);
        claim(level, ChunkPos.containing(center.offset(64 * 16, 0, 0))).setOwningColony(987654, level.getChunkAt(center.offset(64 * 16, 0, 0)));
        helper.assertTrue(ChunkDataHelper.canClaimChunksInRange(level, center.offset(64 * 16, 0, 0), 4), "a claim of a colony that does not exist blocks the range");
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------------------ materials

    private static ItemStack textured(final Block block, final Block material)
    {
        final MaterialTextureData.Builder data = MaterialTextureData.builder();
        ((IMateriallyTexturedBlock) block).getComponents().forEach(component -> data.setComponent(component.getId(), material));
        final ItemStack stack = new ItemStack(block);
        data.writeToItemStack(stack);
        return stack;
    }

    /**
     * Brick stairs of different materials are different items, as every other block of the Architect's Cutter.
     */
    static void brickStairsMaterial(final GameTestHelper helper)
    {
        final List<Block> stairs = new ArrayList<>();
        net.minecraft.core.registries.BuiltInRegistries.BLOCK.forEach(block -> {
            if (block instanceof IMateriallyTexturedBlock && block.asItem() != Items.AIR && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("domum_ornamentum"))
            {
                stairs.add(block);
            }
        });
        helper.assertTrue(stairs.stream().filter(block -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath().endsWith("brick_stair")).count() == 2, "brick stairs: " + stairs);
        for (final Block block : stairs)
        {
            helper.assertTrue(!ItemStackUtils.compareItemStacksIgnoreStackSize(textured(block, Blocks.STONE), textured(block, Blocks.OAK_PLANKS)), block + " of stone and of oak are the same");
            helper.assertTrue(ItemStackUtils.compareItemStacksIgnoreStackSize(textured(block, Blocks.STONE), textured(block, Blocks.STONE)), block + " of stone differs from itself");
        }
        helper.succeed();
    }

    /**
     * An upgrade of the warehouse costs one emerald block, and nothing at the maximum.
     */
    static void warehouseUpgrade(final GameTestHelper helper)
    {
        final ServerPlayer owner = makeConnectedSurvivalPlayer(helper);
        final IColony colony = found(helper, owner, 2, "warehouse");
        final IBuilding warehouse = hut(helper, colony, ModBlocks.blockHutWareHouse, 14, "craftsmanship/storage/warehouse1.blueprint");
        final WarehouseModule module = warehouse.getFirstModuleOccurance(WarehouseModule.class);
        final Runnable upgrade = () -> send(helper, owner, UpgradeWarehouseMessage.TYPE, buf -> buildingHead(buf, warehouse));
        upgrade.run();
        helper.assertTrue(module.getStorageUpgrade() == 0, "the warehouse was upgraded without an emerald block");
        final int max = BuildingWareHouse.MAX_STORAGE_UPGRADE;
        owner.getInventory().add(new ItemStack(Items.EMERALD_BLOCK, max + 2));
        for (int i = 1; i <= max; i++)
        {
            upgrade.run();
            helper.assertTrue(module.getStorageUpgrade() == i && count(owner, Items.EMERALD_BLOCK) == max + 2 - i, "upgrade " + i + ": " + module.getStorageUpgrade());
        }
        upgrade.run();
        helper.assertTrue(module.getStorageUpgrade() == max && count(owner, Items.EMERALD_BLOCK) == 2, "an upgrade past the maximum took an emerald block");
        helper.succeed();
    }
}
