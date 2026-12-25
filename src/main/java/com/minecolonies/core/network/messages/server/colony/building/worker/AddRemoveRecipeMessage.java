package com.minecolonies.core.network.messages.server.colony.building.worker;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.domumornamentum.block.IMateriallyTexturedBlock;
import com.ldtteam.domumornamentum.block.MateriallyTexturedBlockManager;
import com.ldtteam.domumornamentum.recipe.ModRecipeTypes;
import com.ldtteam.domumornamentum.recipe.architectscutter.ArchitectsCutterRecipeInput;
import com.minecolonies.api.advancements.AdvancementTriggers;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.crafting.IRecipeStorage;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.crafting.ModCraftingTypes;
import com.minecolonies.api.crafting.RecipeStorage;
import com.minecolonies.api.inventory.container.ContainerCrafting;
import com.minecolonies.api.inventory.container.ContainerCraftingBrewingstand;
import com.minecolonies.api.inventory.container.ContainerCraftingFurnace;
import com.minecolonies.api.util.BrewingUtils;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.SoundUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.buildings.modules.AbstractCraftingBuildingModule;
import com.minecolonies.core.network.messages.server.AbstractBuildingServerMessage;
import com.minecolonies.core.util.AdvancementUtils;
import com.minecolonies.core.util.DomumOrnamentumUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.minecolonies.api.util.constant.TranslationConstants.MESSAGE_RECIPE_SAVED;
import static com.minecolonies.api.util.constant.TranslationConstants.UNABLE_TO_ADD_RECIPE_MESSAGE;

/**
 * Message class to add and remove recipes.
 */
public class AddRemoveRecipeMessage extends AbstractBuildingServerMessage<IBuilding>
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "add_remove_recipe", AddRemoveRecipeMessage::new);

    /**
     * Toggle the recipe allocation to remove or add.
     */
    private final boolean remove;

    /**
     * The RecipeStorage to add/remove.
     */
    private final IRecipeStorage storage;

    /**
     * Type of the owning module.
     */
    private final int id;

    /**
     * Create a message to add or remove recipes.
     *
     * @param building the building we're executing on.
     * @param remove   true if remove.
     * @param storage  the recipe storage.
     * @param id the unique id of the module.
     */
    public AddRemoveRecipeMessage(final IBuildingView building, final boolean remove, final IRecipeStorage storage, final int id)
    {
        super(TYPE, building);
        this.remove = remove;
        this.storage = storage;
        this.id = id;
    }

    /**
     * Create a message to add or remove recipes. This constructor creates the recipeStorage on its own.
     *
     * @param input         the input.
     * @param gridSize      the gridSize.
     * @param primaryOutput the primary output.
     * @param remove        true if remove.
     * @param building      the building we're executing on.
     * @param id module id.
     * @param additionalOutputs the additional outputs.
     */
    public AddRemoveRecipeMessage(final IBuildingView building, final List<ItemStorage> input, final int gridSize, final ItemStack primaryOutput, final List<ItemStack> additionalOutputs, final boolean remove, final int id)
    {
        super(TYPE, building);
        this.remove = remove;
        this.storage = RecipeStorage.builder()
                .withInputs(input)
                .withPrimaryOutput(primaryOutput)
                .withSecondaryOutputs(additionalOutputs)
                .withGridSize(gridSize)
                .withIntermediate(gridSize == 1 ? Blocks.FURNACE : Blocks.AIR)
                .build();
        this.id = id;
    }

    /**
     * Create a message to add or remove recipes. This constructor creates the recipeStorage on its own.
     *
     * @param input         the input.
     * @param gridSize      the gridSize.
     * @param primaryOutput the primary output.
     * @param remove        true if remove.
     * @param building      the building we're executing on.
     * @param intermediary intermediate block.
     * @param id the module id.
     */
    public AddRemoveRecipeMessage(final IBuildingView building, final List<ItemStorage> input, final int gridSize, final ItemStack primaryOutput, final boolean remove, final Block intermediary, final int id)
    {
        super(TYPE, building);
        this.remove = remove;
        if (gridSize == 1)
        {
            this.storage = RecipeStorage.builder()
                    .withInputs(input)
                    .withPrimaryOutput(primaryOutput)
                    .withGridSize(gridSize)
                    .withIntermediate(intermediary)
                    .build();
        }
        else
        {
            throw new UnsupportedOperationException("Not used now, implement it later if needed..");
        }
        this.id = id;
    }

    /**
     * Transformation from a byteStream.
     *
     * @param buf the used byteBuffer.
     */
    protected AddRemoveRecipeMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        storage = StandardFactoryController.getInstance().deserialize(buf);
        remove = buf.readBoolean();
        this.id = buf.readInt();
    }

    /**
     * Transformation to a byteStream.
     *
     * @param buf the used byteBuffer.
     */
    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        StandardFactoryController.getInstance().serialize(buf, storage);
        buf.writeBoolean(remove);
        buf.writeInt(id);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony, final IBuilding building)
    {
        if (!(building.getModule(id) instanceof final AbstractCraftingBuildingModule module))
        {
            return;
        }

        if (remove)
        {
            module.removeRecipe(storage.getToken());
            SoundUtils.playSuccessSound(player, player.blockPosition());
        }
        else
        {
            final IRecipeStorage recipe = findRecipe(player, building, module);
            if (recipe == null || !module.addRecipe(IColonyManager.getInstance().getRecipeManager().checkOrAddRecipe(recipe)))
            {
                SoundUtils.playErrorSound(player, player.blockPosition());
                MessageUtils.format(UNABLE_TO_ADD_RECIPE_MESSAGE, Component.translatableEscape(building.getBuildingDisplayName())).sendTo(player);
            }
            else
            {
                SoundUtils.playSuccessSound(player, player.blockPosition());
                AdvancementUtils.TriggerAdvancementPlayersForColony(colony, playerMP -> AdvancementTriggers.BUILDING_ADD_RECIPE.get().trigger(playerMP, recipe));
                MessageUtils.format(MESSAGE_RECIPE_SAVED).sendTo(player);
            }
        }

        building.markDirty();
    }

    /**
     * The recipe the player wants to teach, as the server knows it: what his open teaching window shows, or what the Architect's Cutter makes of the ingredients.
     *
     * @param player   the player.
     * @param building the building.
     * @param module   the module the recipe is for.
     * @return the recipe, or null if the message asks for another one.
     */
    @Nullable
    private IRecipeStorage findRecipe(final ServerPlayer player, final IBuilding building, final AbstractCraftingBuildingModule module)
    {
        final IRecipeStorage recipe;
        if (player.containerMenu instanceof final ContainerCrafting menu && menu.getModuleId() == id && menu.getPos().equals(building.getID()))
        {
            final List<ItemStorage> input = new ArrayList<>();
            for (int i = 0; i < menu.craftMatrix.getContainerSize(); i++)
            {
                input.add(new ItemStorage(menu.craftMatrix.getItem(i).copy()));
            }
            // The client does not know what is left in the grid, so this is not compared.
            recipe = RecipeStorage.builder()
                .withInputs(input)
                .withPrimaryOutput(menu.craftResult.getItem(0).copy())
                .withSecondaryOutputs(menu.getRemainingItems().stream().map(ItemStack::copy).toList())
                .withGridSize(menu.isComplete() ? 3 : 2)
                .withIntermediate(Blocks.AIR)
                .build();
        }
        else if (player.containerMenu instanceof final ContainerCraftingFurnace menu && menu.getModuleId() == id && menu.getPos().equals(building.getID()))
        {
            recipe = RecipeStorage.builder()
                .withInputs(List.of(new ItemStorage(menu.getSlot(0).getItem().copy())))
                .withPrimaryOutput(menu.getSlot(1).getItem().copy())
                .withGridSize(1)
                .withIntermediate(Blocks.FURNACE)
                .build();
        }
        else if (player.containerMenu instanceof final ContainerCraftingBrewingstand menu && menu.getModuleId() == id && menu.getPos().equals(building.getID()))
        {
            final ItemStack potion = menu.getSlot(0).getItem();
            final ItemStack ingredient = menu.getSlot(3).getItem();
            final ItemStack output = BrewingUtils.mix(player.level(), ingredient, potion);
            if (output == potion)
            {
                return null;
            }
            recipe = RecipeStorage.builder()
                .withInputs(List.of(new ItemStorage(potion.copy(), 3, false), new ItemStorage(ingredient.copy())))
                .withPrimaryOutput(output.copyWithCount(3))
                .withGridSize(1)
                .withIntermediate(Blocks.BREWING_STAND)
                .build();
        }
        else if (module.canLearn(ModCraftingTypes.ARCHITECTS_CUTTER.get()))
        {
            recipe = findCutterRecipe(player.level());
        }
        else
        {
            return null;
        }

        if (recipe == null || recipe.getPrimaryOutput().isEmpty() || !ItemStack.matches(recipe.getPrimaryOutput(), storage.getPrimaryOutput())
              || !sameInput(recipe.getInput(), storage.getInput()))
        {
            return null;
        }
        return recipe;
    }

    /**
     * The Architect's Cutter window is no menu, so its recipes are looked up for the ingredients in the message, the way the window does it.
     *
     * @param level the level.
     * @return the recipe, or null if the cutter does not make all the outputs in the message.
     */
    @Nullable
    private IRecipeStorage findCutterRecipe(final ServerLevel level)
    {
        final List<ItemStorage> input = storage.getInput();
        final SimpleContainer materials = new SimpleContainer(MateriallyTexturedBlockManager.getInstance().getMaxTexturableComponentCount());
        if (input.isEmpty() || input.size() > materials.getContainerSize() || input.stream().anyMatch(item -> item.isEmpty() || item.getAmount() != 1))
        {
            return null;
        }
        for (int i = 0; i < input.size(); i++)
        {
            materials.setItem(i, input.get(i).getItemStack().copyWithCount(1));
        }

        final ArchitectsCutterRecipeInput cutterInput = new ArchitectsCutterRecipeInput(materials);
        final List<ItemStack> possible = level.recipeAccess().recipeMap()
            .getRecipesFor(ModRecipeTypes.ARCHITECTS_CUTTER.get(), cutterInput, level)
            .map(holder -> holder.value().assemble(cutterInput))
            .filter(output -> {
                final IMateriallyTexturedBlock block = DomumOrnamentumUtils.getBlock(output);
                return block != null && block.getComponents().size() == input.size();
            })
            .toList();

        final List<ItemStack> wanted = new ArrayList<>(storage.getAlternateOutputs());
        wanted.add(storage.getPrimaryOutput());
        if (wanted.size() > possible.size() || !wanted.stream().allMatch(output -> possible.stream().anyMatch(made -> ItemStack.matches(made, output))))
        {
            return null;
        }

        return RecipeStorage.builder()
            .withInputs(input)
            .withPrimaryOutput(storage.getPrimaryOutput())
            .withAlternateOutputs(storage.getAlternateOutputs())
            .withGridSize(3)
            .withRecipeType(com.minecolonies.api.crafting.ModRecipeTypes.MULTI_OUTPUT_ID)
            .build();
    }

    /**
     * Whether two lists of ingredients are the same, slot by slot.
     */
    private static boolean sameInput(final List<ItemStorage> first, final List<ItemStorage> second)
    {
        if (first.size() != second.size())
        {
            return false;
        }
        for (int i = 0; i < first.size(); i++)
        {
            final ItemStorage a = first.get(i);
            final ItemStorage b = second.get(i);
            if (a.isEmpty() && b.isEmpty())
            {
                continue;
            }
            if (a.getAmount() != b.getAmount() || !ItemStack.isSameItemSameComponents(a.getItemStack(), b.getItemStack()))
            {
                return false;
            }
        }
        return true;
    }
}
