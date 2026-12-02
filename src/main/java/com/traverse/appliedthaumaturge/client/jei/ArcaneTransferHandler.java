package com.traverse.appliedthaumaturge.client.jei;

import appeng.client.integrations.jei.JEIPlugin;
import appeng.core.localization.ItemModText;
import appeng.integration.modules.itemlists.TransferHelper;
import appeng.menu.me.items.CraftingTermMenu;
import com.traverse.appliedthaumaturge.menu.ArcaneRecipeTarget;
import com.traverse.appliedthaumaturge.menu.ArcaneTermMenu;
import com.traverse.appliedthaumaturge.network.ArcaneTransferPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.transfer.RecipeTransferResult;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

public class ArcaneTransferHandler<M extends AbstractContainerMenu & ArcaneRecipeTarget, R>
        implements IRecipeTransferHandler<M, R> {
    private static final int MAX_CANDIDATES = 32;
    private static final int GRID_SLOTS = 9;

    private final IRecipeTransferHandlerHelper helper;
    private final Class<M> menuClass;
    @Nullable
    private final MenuType<M> menuType;
    private final IRecipeType<R> recipeType;
    private final int slotCount;

    public ArcaneTransferHandler(IRecipeTransferHandlerHelper helper, Class<M> menuClass, @Nullable MenuType<M> menuType,
                                IRecipeType<R> recipeType, int slotCount) {
        this.helper = helper;
        this.menuClass = menuClass;
        this.menuType = menuType;
        this.recipeType = recipeType;
        this.slotCount = slotCount;
    }

    @Override
    public Class<? extends M> getContainerClass() {
        return menuClass;
    }

    @Override
    public Optional<MenuType<M>> getMenuType() {
        return Optional.ofNullable(menuType);
    }

    @Override
    public IRecipeType<R> getRecipeType() {
        return recipeType;
    }

    @Override
    public IRecipeTransferError transferRecipe(IRecipeTransferContext<R, M> context, boolean doTransfer) {
        List<IRecipeSlotView> inputs = context.getRecipeSlots().getSlotViews(RecipeIngredientRole.INPUT);
        if (inputs.size() < GRID_SLOTS) {
            return helper.createInternalError();
        }
        int transferCount = Math.min(slotCount, inputs.size());
        List<List<ItemStack>> slots = new ArrayList<>(transferCount);
        for (int i = 0; i < transferCount; i++) {
            slots.add(inputs.get(i).getItemStacks().limit(MAX_CANDIDATES).map(ItemStack::copy).toList());
        }
        boolean craftMissing = Minecraft.getInstance().hasControlDown();
        if (context.getContainer() instanceof ArcaneTermMenu terminal) {
            CraftingTermMenu.MissingIngredientSlots missing = terminal.findMissingIngredients(slots);
            long needed = slots.stream().filter(candidates -> !candidates.isEmpty()).count();
            if (needed > 0 && missing.missingSlots().size() == needed) {
                List<IRecipeSlotView> missingViews = missing.missingSlots().stream().map(inputs::get).toList();
                return helper.createUserErrorForMissingSlots(ItemModText.NO_ITEMS.text(), missingViews);
            }
            if (!doTransfer && missing.totalSize() > 0) {
                int color = missing.anyMissing() ? TransferHelper.ORANGE_PLUS_BUTTON_COLOR : TransferHelper.BLUE_PLUS_BUTTON_COLOR;
                return new MissingRenderer(missing, craftMissing, color);
            }
        }
        if (!doTransfer) {
            return null;
        }
        ClientPacketDistributor.sendToServer(new ArcaneTransferPacket(context.getContainer().containerId, slots, craftMissing));
        context.completeRecipeTransfer(RecipeTransferResult.SUCCESS);
        return null;
    }

    @SuppressWarnings("removal")
    @Override
    public IRecipeTransferError transferRecipe(M menu, R recipe, IRecipeSlotsView view,
                                               Player player, boolean maxTransfer, boolean doTransfer) {
        return helper.createInternalError();
    }

    private record MissingRenderer(CraftingTermMenu.MissingIngredientSlots slots, boolean craftMissing, int color)
            implements IRecipeTransferError {
        @Override
        public Type getType() {
            return Type.COSMETIC;
        }

        @Override
        public int getButtonHighlightColor() {
            return color;
        }

        @Override
        public void showError(GuiGraphicsExtractor graphics, int mouseX, int mouseY, IRecipeSlotsView view, int recipeX, int recipeY) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(recipeX, recipeY);
            List<IRecipeSlotView> inputs = view.getSlotViews(RecipeIngredientRole.INPUT);
            for (int i = 0; i < inputs.size(); i++) {
                if (slots.missingSlots().contains(i)) {
                    inputs.get(i).drawHighlight(graphics, TransferHelper.RED_SLOT_HIGHLIGHT_COLOR);
                } else if (slots.craftableSlots().contains(i)) {
                    inputs.get(i).drawHighlight(graphics, TransferHelper.BLUE_SLOT_HIGHLIGHT_COLOR);
                }
            }
            graphics.pose().popMatrix();
            JEIPlugin.drawHoveringText(graphics, TransferHelper.createCraftingTooltip(slots, craftMissing, true), mouseX, mouseY);
        }
    }
}
