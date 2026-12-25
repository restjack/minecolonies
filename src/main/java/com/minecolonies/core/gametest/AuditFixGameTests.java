package com.minecolonies.core.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.ldtteam.structurize.client.rendertask.tasks.BoxPreviewData;
import com.ldtteam.structurize.management.Manager;
import com.ldtteam.structurize.operations.RedoOperation;
import com.ldtteam.structurize.operations.RemoveEntityOperation;
import com.ldtteam.structurize.operations.UndoOperation;
import com.ldtteam.structurize.placement.SimplePlacementContext;
import com.ldtteam.structurize.placement.StructurePlacementUtils;
import com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers;
import com.ldtteam.structurize.util.ChangeStorage;
import com.ldtteam.structurize.util.PlacementSettings;
import com.ldtteam.structurize.util.ScanToolData;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.managers.interfaces.IRaiderManager;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.colony.requestsystem.token.StandardToken;
import com.minecolonies.api.entity.ModEntities;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.Colony;
import com.minecolonies.core.colony.ColonyList;
import com.minecolonies.core.colony.requestsystem.RsFlags;
import com.minecolonies.core.colony.requestsystem.data.StandardRequestSystemDeliveryManJobDataStore;
import com.minecolonies.core.colony.requestsystem.management.IStandardRequestManager;
import com.minecolonies.core.colony.requestsystem.wait.RequestWaitTracker;
import com.minecolonies.core.colony.storage.ColonyStorage;
import com.minecolonies.core.commands.generalcommands.ScanCommand;
import com.minecolonies.core.quests.rewards.ItemRewardTemplate;
import com.minecolonies.core.tileentities.TileEntityRack;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.minecolonies.core.gametest.MinecoloniesGameTests.makeConnectedSurvivalPlayer;

/**
 * What a load, a scan, an undo or a backup must keep, and small things that went wrong in single places. One glob: {@code minecolonies:auditfix_*}.
 */
public final class AuditFixGameTests
{
    static final Map<String, Consumer<GameTestHelper>> TESTS = Map.ofEntries(
      Map.entry("auditfix_arm_swing_ends", AuditFixGameTests::arm_swing_ends),
      Map.entry("auditfix_waiting_requests_after_load", AuditFixGameTests::waiting_requests_after_load),
      Map.entry("auditfix_nightfall_once_across_load", AuditFixGameTests::nightfall_once_across_load),
      Map.entry("auditfix_hanging_entities_scan", AuditFixGameTests::hanging_entities_scan),
      Map.entry("auditfix_undo_in_its_dimension", AuditFixGameTests::undo_in_its_dimension),
      Map.entry("auditfix_colony_id_after_restore", AuditFixGameTests::colony_id_after_restore),
      Map.entry("auditfix_waypoint_state_saved", AuditFixGameTests::waypoint_state_saved),
      Map.entry("auditfix_unloaded_racks_not_full", AuditFixGameTests::unloaded_racks_not_full),
      Map.entry("auditfix_courier_list_sync", AuditFixGameTests::courier_list_sync),
      Map.entry("auditfix_quest_potion_and_advancements", AuditFixGameTests::quest_potion_and_advancements),
      Map.entry("auditfix_quest_reward_twice", AuditFixGameTests::quest_reward_twice),
      Map.entry("auditfix_tall_plant_items", AuditFixGameTests::tall_plant_items),
      Map.entry("auditfix_scan_command_size", AuditFixGameTests::scan_command_size));

    private AuditFixGameTests()
    {
    }

    static void register(final net.neoforged.neoforge.event.RegisterGameTestsEvent event)
    {
        TESTS.forEach((name, test) -> event.registerTest(
          Identifier.fromNamespaceAndPath(Constants.MOD_ID, name),
          info -> new MinecoloniesGameTestInstance(info, test),
          MinecoloniesGameTestRegistrar.isolatedColonyData(event, name)));
    }

    private static CompoundTag save(final IColony colony, final ServerLevel level)
    {
        return ((Colony) colony).write(new CompoundTag(), level.registryAccess()).copy();
    }

    private static Colony load(final GameTestHelper helper, final CompoundTag saved)
    {
        final Colony loaded = MinecoloniesGameTests.loadDetached(saved.copy(), helper.getLevel());
        helper.assertTrue(loaded != null, "the saved colony did not load");
        return loaded;
    }

    // ------------------------------------------------------------------ entities

    /** A citizen and a camp raider finish an arm swing. */
    public static void arm_swing_ends(final GameTestHelper helper)
    {
        final RsFixture f = RsFixture.found(helper, "auditfix swing", 1, false);
        final ICitizenData citizen = f.spawn(new BlockPos(4, 1, 8), true);
        final Mob raider = ModEntities.CAMP_BARBARIAN.create(f.level, EntitySpawnReason.COMMAND);
        final BlockPos at = helper.absolutePos(new BlockPos(20, 1, 20));
        raider.snapTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0, 0);
        raider.setNoAi(true);
        raider.setPersistenceRequired();
        f.level.addFreshEntity(raider);
        final List<LivingEntity> swinging = List.of(citizen.getEntity().orElseThrow(), raider);
        helper.runAfterDelay(5, () -> {
            swinging.forEach(e -> e.swing(InteractionHand.MAIN_HAND));
            helper.assertTrue(swinging.stream().allMatch(e -> e.swinging), "fixture: nobody swings");
            helper.runAfterDelay(12, () -> {
                for (final LivingEntity entity : swinging)
                {
                    helper.assertTrue(!entity.swinging, entity.getType() + " still swings its arm after 12 ticks");
                }
                raider.discard();
                helper.succeed();
            });
        });
    }

    // ------------------------------------------------------------------ loading a colony

    /**
     * A request that waits for the player and one that waits in the retry queue are known to the wait tracker again after a load: new stock wakes them, and
     * the players are not told about them a second time.
     */
    public static void waiting_requests_after_load(final GameTestHelper helper)
    {
        RsFlags.overrideReservations(true);
        RsFlags.overrideSmartRetry(true);
        final RsFixture f = RsFixture.found(helper, "auditfix wait", 2, false);
        final IToken<?> diamonds = f.builder.createRequest(new Stack(new ItemStack(Items.DIAMOND, 4), 4, 4), false);
        helper.assertTrue(f.isWithPlayer(diamonds), "fixture: the diamonds are " + f.describe(diamonds));
        helper.assertTrue(f.tracker().notifier().sentCount() == 1, "fixture: " + f.tracker().notifier().recent());

        final Colony loaded = load(helper, save(f.colony, f.level));

        // Something could bring logs: that request waits in the retry queue, not at the player.
        f.place(ModBlocks.blockHutLumberjack, new BlockPos(24, 1, 22), "fundamentals/lumberjack1.blueprint");
        final IToken<?> logs = f.builder.createRequest(new Stack(new ItemStack(Items.OAK_LOG, 8), 8, 8), false);
        helper.assertTrue(f.isRetrying(logs), "fixture: the logs are " + f.describe(logs));
        final IStandardRequestManager retrying = (IStandardRequestManager) load(helper, save(f.colony, f.level)).getRequestManager();
        retrying.tick();
        helper.assertTrue(retrying.getWaitTracker().waiter(logs) != null, "the request in the retry queue is not in the tracker after the load");

        final IStandardRequestManager manager = (IStandardRequestManager) loaded.getRequestManager();
        final RequestWaitTracker tracker = manager.getWaitTracker();
        manager.tick();
        helper.assertTrue(tracker.waiter(diamonds) != null, "the request that waits for the player is not in the tracker after the load");
        helper.assertTrue(tracker.waiterCount() == 1, "waiters after the load: " + tracker.waiterCount());

        // Looked at again without new stock: it stays with the player, who is not told again.
        tracker.wake(diamonds);
        manager.tick();
        helper.assertTrue(manager.getPlayerResolver().getAllAssignedRequests().contains(diamonds), "nothing changed: still with the player");
        helper.assertTrue(tracker.notifier().sentCount() == 0, "the players were told again: " + tracker.notifier().recent());

        helper.runAfterDelay(RequestWaitTracker.WAKE_COOLDOWN + 5, () -> {
            f.stock(0, new ItemStack(Items.DIAMOND, 4));
            manager.onStockAvailable(new ItemStack(Items.DIAMOND));
            manager.tick();
            helper.assertTrue(!manager.getPlayerResolver().getAllAssignedRequests().contains(diamonds), "the diamonds are in the warehouse, but the request still waits for the player");
            helper.assertTrue(tracker.notifier().recent().stream().noneMatch(m -> m.startsWith("PLAYER_REQUIRED")), "the players were told again: " + tracker.notifier().recent());
            RsFlags.overrideReservations(null);
            RsFlags.overrideSmartRetry(null);
            helper.succeed();
        });
    }

    private static void setTime(final ServerLevel level, final long ticks)
    {
        level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), ticks);
    }

    private static void checkDayTime(final Colony colony)
    {
        try
        {
            final Method check = Colony.class.getDeclaredMethod("checkDayTime");
            check.setAccessible(true);
            check.invoke(colony);
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Nightfall runs once per night, also when the colony is saved and loaded in the night; the morning after counts as a new day; a save without the day
     * state takes it from the clock; the raid planned for the next night is kept.
     */
    public static void nightfall_once_across_load(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Colony colony = (Colony) MinecoloniesGameTests.foundGameTestColony(helper, "auditfix night");
        colony.getRaiderManager().setCanHaveRaiderEvents(false);
        try
        {
            setTime(level, 6000L);
            checkDayTime(colony);
            setTime(level, 16000L);
            checkDayTime(colony);
            final int nights = colony.getRaiderManager().getNightsSinceLastRaid();
            helper.assertTrue(nights == 1, "fixture: one nightfall, but " + nights + " nights");
            final CompoundTag night = save(colony, level);

            final Colony sameNight = load(helper, night);
            checkDayTime(sameNight);
            helper.assertTrue(sameNight.getRaiderManager().getNightsSinceLastRaid() == nights,
              "nightfall ran again after the load: " + sameNight.getRaiderManager().getNightsSinceLastRaid() + " nights");

            final CompoundTag old = night.copy();
            old.remove("isday");
            final Colony oldSave = load(helper, old);
            checkDayTime(oldSave);
            helper.assertTrue(oldSave.getRaiderManager().getNightsSinceLastRaid() == nights, "an older save counts the load as nightfall");

            // Saved in the night, loaded in the morning: the day advances. An older save loaded by day still gets its next nightfall.
            setTime(level, 30000L);
            final Colony morning = load(helper, night);
            final int day = morning.getDay();
            checkDayTime(morning);
            helper.assertTrue(morning.getDay() == day + 1, "the morning after the load was skipped: day " + morning.getDay() + ", was " + day);
            final Colony oldByDay = load(helper, old);
            checkDayTime(oldByDay);
            helper.assertTrue(oldByDay.getRaiderManager().getNightsSinceLastRaid() == nights, "nightfall ran by day");
            setTime(level, 40000L);
            checkDayTime(oldByDay);
            helper.assertTrue(oldByDay.getRaiderManager().getNightsSinceLastRaid() == nights + 1, "the next nightfall did not run");

            // The planned raid.
            helper.assertTrue(!colony.getRaiderManager().willRaidTonight(), "fixture: a raid is planned");
            helper.assertTrue(!load(helper, save(colony, level)).getRaiderManager().willRaidTonight(), "a raid appeared with the load");
            colony.getRaiderManager().setRaidNextNight(new IRaiderManager.RaidSettings(true, "pirate_raid", false, 7, new BlockPos(10, -60, 20)));
            final CompoundTag planned = save(colony, level);
            final Colony withRaid = load(helper, planned);
            helper.assertTrue(withRaid.getRaiderManager().willRaidTonight(), "the planned raid is gone after the load");
            final CompoundTag first = new CompoundTag();
            final CompoundTag second = new CompoundTag();
            colony.getRaiderManager().write(first);
            withRaid.getRaiderManager().write(second);
            helper.assertTrue(first.equals(second), "the raid data changed with the load: " + first + " / " + second);
            helper.succeed();
        }
        finally
        {
            setTime(level, 6000L);
        }
    }

    /** The block a waypoint was stored with is still known after a load. */
    public static void waypoint_state_saved(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final IColony colony = MinecoloniesGameTests.foundGameTestColony(helper, "auditfix waypoint");
        final BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        final BlockState state = Blocks.OAK_FENCE.defaultBlockState();
        colony.addWayPoint(pos, state);
        final BlockState loaded = load(helper, save(colony, level)).getWayPoints().get(pos);
        helper.assertTrue(state.equals(loaded), "the waypoint's block is " + loaded + " after the load, it was " + state);
        helper.succeed();
    }

    /** A colony that comes back from a backup takes its old id, and the colonies founded after it get free ones. */
    public static void colony_id_after_restore(final GameTestHelper helper)
    {
        final ColonyList<IColony> list = new ColonyList<>();
        for (int id = 1; id <= 5; id++)
        {
            list.add(colonyWithId(id));
        }
        list.remove(3);
        list.add(colonyWithId(3));
        helper.assertTrue(list.getTopID() == 5, "the highest id is " + list.getTopID() + " after id 3 came back, not 5");
        helper.assertTrue(nextId(list) == 6, "the next id is taken or skips one");

        // Several free ids, one of them comes back: the others are given out once each.
        list.add(colonyWithId(6));
        list.remove(2);
        list.remove(3);
        list.remove(4);
        list.add(colonyWithId(4));
        final List<Integer> next = List.of(nextId(list), nextId(list), nextId(list));
        helper.assertTrue(List.of(2, 3, 7).equals(next), "the next ids are " + next);

        // Loading in saved order still finds the gaps.
        final ColonyList<IColony> loaded = new ColonyList<>();
        loaded.add(colonyWithId(1));
        loaded.add(colonyWithId(4));
        final List<Integer> gaps = List.of(nextId(loaded), nextId(loaded), nextId(loaded));
        helper.assertTrue(List.of(3, 2, 5).equals(gaps), "the next ids after a load are " + gaps);
        helper.succeed();
    }

    private static IColony colonyWithId(final int id)
    {
        return (IColony) Proxy.newProxyInstance(IColony.class.getClassLoader(), new Class<?>[] {IColony.class}, (proxy, method, args) -> switch (method.getName())
        {
            case "getID" -> id;
            case "getName" -> "colony " + id;
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    private static int nextId(final ColonyList<IColony> list)
    {
        try
        {
            final Method next = ColonyList.class.getDeclaredMethod("getNextColonyID");
            next.setAccessible(true);
            return (int) next.invoke(list);
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ storage and couriers

    /** Full racks count as full storage, but not while other racks of the warehouse are not loaded. */
    public static void unloaded_racks_not_full(final GameTestHelper helper)
    {
        final RsFixture f = RsFixture.found(helper, "auditfix racks", 1, false);
        final ColonyStorage storage = ColonyStorage.of(f.colony);
        helper.assertTrue(!storage.isFull(), "an empty rack is not full");
        for (final BlockPos container : f.warehouse.getContainers())
        {
            if (f.level.getBlockEntity(container) instanceof final TileEntityRack rack)
            {
                for (int slot = 0; slot < rack.getInventory().getSlots(); slot++)
                {
                    rack.getInventory().insertItem(slot, new ItemStack(Items.STONE, 64), false);
                }
            }
        }
        helper.assertTrue(storage.isFull(), "all racks are full: " + storage.usage());
        f.warehouse.addContainerPosition(f.racks.get(0).offset(4000, 0, 0));
        helper.assertTrue(!storage.isFull(), "a rack that is not loaded may have room");
        helper.succeed();
    }

    /** The client gets the tasks of a courier as they are: a delivery he carries is not in the queue twice. */
    public static void courier_list_sync(final GameTestHelper helper)
    {
        final StandardRequestSystemDeliveryManJobDataStore store = new StandardRequestSystemDeliveryManJobDataStore();
        store.setId(new StandardToken(UUID.randomUUID()));
        final IToken<?> carried = new StandardToken(UUID.randomUUID());
        final IToken<?> waiting = new StandardToken(UUID.randomUUID());
        store.getQueue().add(carried);
        store.getQueue().add(waiting);
        store.getOngoingDeliveries().add(carried);
        final RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        StandardFactoryController.getInstance().serialize(buffer, store);
        final StandardRequestSystemDeliveryManJobDataStore read = StandardFactoryController.getInstance().deserialize(buffer);
        helper.assertTrue(List.copyOf(read.getQueue()).equals(List.of(carried, waiting)), "the queue has " + read.getQueue().size() + " tasks, not 2");
        helper.assertTrue(read.getOngoingDeliveries().equals(java.util.Set.of(carried)), "carried: " + read.getOngoingDeliveries());
        helper.succeed();
    }

    // ------------------------------------------------------------------ data files

    private static JsonObject json(final String path)
    {
        try (InputStream in = AuditFixGameTests.class.getClassLoader().getResourceAsStream(path))
        {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (final IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    /** An item reward is given each time the quest is completed, and what does not fit into the inventory is dropped. */
    public static void quest_reward_twice(final GameTestHelper helper)
    {
        final var reward = new ItemRewardTemplate(new ItemStack(Items.DIAMOND, 3));
        for (int i = 1; i <= 2; i++)
        {
            final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
            reward.applyReward(null, player, null);
            helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 3, "completion " + i + " gave " + player.getInventory().countItem(Items.DIAMOND) + " of 3");
        }

        final ServerPlayer full = makeConnectedSurvivalPlayer(helper);
        for (int slot = 0; slot < full.getInventory().getNonEquipmentItems().size(); slot++)
        {
            full.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        final BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4));
        full.teleportTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
        reward.applyReward(null, full, null);
        final int dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(4))
          .stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).filter(s -> s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(full.getInventory().countItem(Items.DIAMOND) + dropped == 3, "a full inventory left " + dropped + " of 3 on the ground");
        helper.succeed();
    }

    /** The potion of the alchemy quest has a translated name and lore, and the background of every advancement tab exists. */
    public static void quest_potion_and_advancements(final GameTestHelper helper)
    {
        final JsonObject reward = json("data/minecolonies/colony/quests/general/alchemy.json").getAsJsonArray("rewards").get(0).getAsJsonObject();
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        ItemRewardTemplate.createReward(helper.getLevel().registryAccess(), reward).applyReward(null, player, null);
        final ItemStack potion = player.getInventory().getNonEquipmentItems().stream().filter(s -> s.is(Items.POTION)).findFirst().orElse(ItemStack.EMPTY);
        helper.assertTrue(!potion.isEmpty(), "no potion");
        final Component name = potion.get(net.minecraft.core.component.DataComponents.ITEM_NAME);
        final ItemLore lore = potion.get(net.minecraft.core.component.DataComponents.LORE);
        helper.assertTrue(name != null && name.getContents() instanceof TranslatableContents, "the potion is called " + name);
        helper.assertTrue(lore != null && lore.lines().size() == 1 && lore.lines().get(0).getContents() instanceof TranslatableContents, "the lore is " + lore);

        int tabs = 0;
        for (final var advancement : helper.getLevel().getServer().getAdvancements().getAllAdvancements())
        {
            if (!advancement.id().getNamespace().equals(Constants.MOD_ID) || advancement.value().display().isEmpty())
            {
                continue;
            }
            final var background = advancement.value().display().get().getBackground();
            if (background.isPresent())
            {
                tabs++;
                final Identifier file = background.get().texturePath();
                helper.assertTrue(!file.getPath().contains("textures/textures") && !file.getPath().endsWith(".png.png"), advancement.id() + " has the background " + file);
                if (!file.getNamespace().equals("minecraft"))
                {
                    helper.assertTrue(AuditFixGameTests.class.getClassLoader().getResource("assets/" + file.getNamespace() + "/" + file.getPath()) != null, "missing " + file);
                }
            }
        }
        helper.assertTrue(tabs == 3, "advancement tabs: " + tabs);
        helper.succeed();
    }

    // ------------------------------------------------------------------ Structurize

    /** A tall plant needs one item, not one for each half. */
    public static void tall_plant_items(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        final BlockState lower = Blocks.PEONY.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
        final SimplePlacementContext context = new SimplePlacementContext(false, new PlacementSettings());
        final List<ItemStack> forLower = PlacementHandlers.getHandler(level, pos, lower).getRequiredItems(level, pos, lower, null, context);
        final BlockState upper = lower.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
        final List<ItemStack> forUpper = PlacementHandlers.getHandler(level, pos.above(), upper).getRequiredItems(level, pos.above(), upper, null, context);
        helper.assertTrue(forLower.size() == 1 && forLower.get(0).is(Items.PEONY) && forLower.get(0).getCount() == 1, "the lower half needs " + forLower);
        helper.assertTrue(forUpper.isEmpty(), "the upper half needs " + forUpper);
        helper.succeed();
    }

    /** The size of a scan is compared as a whole number, also when it is larger than an int. */
    public static void scan_command_size(final GameTestHelper helper)
    {
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final BlockPos from = helper.absolutePos(new BlockPos(0, 1, 0));
        // 2048 * 1024 * 2048 blocks: 0 as an int. The command has to return without looking at the blocks.
        final ScanToolData.Slot slot = new ScanToolData.Slot("auditfix_large", new BoxPreviewData(from, from.offset(2047, 1023, 2047), Optional.empty()));
        final long start = System.nanoTime();
        ScanCommand.saveStructure(helper.getLevel(), player, slot, false);
        final long ms = (System.nanoTime() - start) / 1_000_000L;
        helper.assertTrue(ms < 5000, "the scan was not refused, it took " + ms + " ms");
        helper.succeed();
    }

    /** A blueprint is pasted, and exactly one entity of the kind hangs near the place, on bricks only. */
    private static void assertHangs(final GameTestHelper helper, final Class<? extends HangingEntity> kind, final BlockPos around, final String what)
    {
        final List<? extends HangingEntity> found = helper.getLevel().getEntitiesOfClass(kind, new AABB(around).inflate(4.0D));
        helper.assertTrue(found.size() == 1, what + ": found " + found.size() + ", not 1");
        helper.assertTrue(helper.getLevel().getBlockState(found.get(0).getPos()).isAir(), what + ": it hangs inside a block");
        helper.assertTrue(found.get(0).survives(), what + ": it hangs in the wrong place and falls off");
    }

    private static void paste(final ServerLevel level, final CompoundTag blueprint, final BlockPos at, final Rotation rotation)
    {
        final Blueprint loaded = BlueprintUtil.readBlueprintFromNBT(blueprint.copy());
        StructurePlacementUtils.loadAndPlaceStructureWithRotation(level, loaded, at, rotation, Mirror.NONE, true, null);
    }

    /**
     * Hangs the entity on a wall that is just as large, scans the wall and pastes the scan again in every rotation, and once from a scan that was saved with
     * the world position of the entity, as older scans are.
     */
    private static void scanAndPaste(final GameTestHelper helper, final int z, final int size, final Function<BlockPos, HangingEntity> hang)
    {
        final ServerLevel level = helper.getLevel();
        final BlockPos wall = helper.absolutePos(new BlockPos(0, 2, z));
        helper.assertTrue(Math.abs((long) wall.getX()) + Math.abs((long) wall.getZ()) > 32, "fixture: the wall is too close to 0,0");
        for (int x = 0; x < size; x++)
        {
            for (int y = 0; y < size; y++)
            {
                level.setBlock(wall.offset(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        final HangingEntity entity = hang.apply(wall.south());
        final Class<? extends HangingEntity> kind = entity.getClass();
        final BlockPos hangsIn = entity.getPos();
        level.addFreshEntity(entity);
        assertHangs(helper, kind, wall, "fixture " + kind.getSimpleName());

        final CompoundTag scan = BlueprintUtil.writeBlueprintToNBT(
          BlueprintUtil.createBlueprint(level, wall, true, (short) size, (short) size, (short) 2, "auditfix_wall", Optional.empty()));
        final ListTag entities = scan.getListOrEmpty("entities");
        helper.assertTrue(entities.size() == 1, "fixture: the scan holds " + entities.size() + " entities");
        final CompoundTag older = scan.copy();
        older.getListOrEmpty("entities").getCompoundOrEmpty(0).putIntArray("block_pos", new int[] {hangsIn.getX(), hangsIn.getY(), hangsIn.getZ()});

        for (final Rotation rotation : Rotation.values())
        {
            paste(level, scan, wall.offset(10 + 10 * rotation.ordinal(), 0, 0), rotation);
        }
        paste(level, older, wall.offset(0, 0, 10), Rotation.NONE);
        helper.runAfterDelay(40, () -> {
            for (final Rotation rotation : Rotation.values())
            {
                assertHangs(helper, kind, wall.offset(10 + 10 * rotation.ordinal(), 0, 0), kind.getSimpleName() + " pasted with " + rotation);
            }
            assertHangs(helper, kind, wall.offset(0, 0, 10), kind.getSimpleName() + " pasted from an older scan");
        });
    }

    /** An item frame and a painting of two by two blocks hang in the same place after a scan, saving, loading and pasting. */
    public static void hanging_entities_scan(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        MinecoloniesGameTests.foundGameTestColony(helper, "auditfix hanging", new BlockPos(-6, 1, -6));
        scanAndPaste(helper, 0, 1, pos -> {
            final ItemFrame frame = new ItemFrame(level, pos, Direction.SOUTH);
            frame.setItem(new ItemStack(Items.CLOCK), false);
            return frame;
        });
        scanAndPaste(helper, 20, 2, pos -> new Painting(level, pos, Direction.SOUTH,
          level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(PaintingVariants.BUST)));
        helper.runAfterDelay(45, helper::succeed);
    }

    /** Undo, redo and removing entities change the dimension they were asked for, whichever dimension ticks first. */
    public static void undo_in_its_dimension(final GameTestHelper helper)
    {
        final ServerLevel here = helper.getLevel();
        final ServerLevel nether = here.getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null && nether != here, "fixture: no second dimension");
        final BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3)).atY(60);
        final BlockState before = Blocks.STONE.defaultBlockState();
        final BlockState after = Blocks.GOLD_BLOCK.defaultBlockState();

        // A change in the Nether; the same block stands at the same place here.
        nether.setBlock(pos, before, Block.UPDATE_ALL);
        final ChangeStorage change = new ChangeStorage(Component.literal("auditfix"), UUID.randomUUID());
        change.addPreviousDataFor(pos, nether);
        nether.setBlock(pos, after, Block.UPDATE_ALL);
        change.addPostDataFor(pos, nether);
        here.setBlock(pos, after, Block.UPDATE_ALL);

        final UndoOperation undo = new UndoOperation(null, change);
        helper.assertTrue(!undo.apply(here) && here.getBlockState(pos).equals(after), "undo changed the wrong dimension: " + here.getBlockState(pos));
        helper.assertTrue(undo.apply(nether) && nether.getBlockState(pos).equals(before), "undo did not change its dimension: " + nether.getBlockState(pos));

        here.setBlock(pos, before, Block.UPDATE_ALL);
        final RedoOperation redo = new RedoOperation(null, change);
        helper.assertTrue(!redo.apply(here) && here.getBlockState(pos).equals(before), "redo changed the wrong dimension: " + here.getBlockState(pos));
        helper.assertTrue(redo.apply(nether) && nether.getBlockState(pos).equals(after), "redo did not change its dimension: " + nether.getBlockState(pos));

        // The undo can be undone as well, in the same place.
        final UndoOperation undoAgain = new UndoOperation(null, undo.getChangeStorage());
        nether.setBlock(pos, before, Block.UPDATE_ALL);
        helper.assertTrue(!undoAgain.apply(here), "the undo of an undo ran in the wrong dimension");
        helper.assertTrue(undoAgain.apply(nether) && nether.getBlockState(pos).equals(after), "the undo of an undo did not run: " + nether.getBlockState(pos));

        // An operation for a dimension that unloads is dropped.
        Manager.addToQueue(new UndoOperation(null, change));
        Manager.onWorldUnload(nether);
        Manager.onWorldTick(nether);
        helper.assertTrue(nether.getBlockState(pos).equals(after), "an operation of an unloaded dimension stayed in the queue");

        // Entities: the player asked for it here.
        final ServerPlayer player = makeConnectedSurvivalPlayer(helper);
        final ArmorStand stand = EntityType.ARMOR_STAND.create(here, EntitySpawnReason.COMMAND);
        stand.snapTo(pos.getX() + 0.5D, pos.getY() + 1, pos.getZ() + 0.5D, 0, 0);
        here.addFreshEntity(stand);
        final RemoveEntityOperation remove = new RemoveEntityOperation(player, pos.offset(-2, -2, -2), pos.offset(3, 3, 3), EntityType.ARMOR_STAND);
        helper.assertTrue(!remove.apply(nether) && stand.isAlive(), "entities were looked for in the wrong dimension");
        helper.assertTrue(remove.apply(here) && !stand.isAlive(), "the entity is still there");

        nether.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        here.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.succeed();
    }
}
