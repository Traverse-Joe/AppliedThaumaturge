package com.traverse.appliedthaumaturge.menu;

import appeng.api.config.Actionable;
import appeng.api.inventories.InternalInventory;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.helpers.ICraftingGridMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.GuiSync;
import appeng.menu.guisync.ClientActionKey;
import appeng.menu.me.common.MEStorageMenu;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.PlayerInternalInventory;
import com.leclowndu93150.thaumaturge.api.recipe.ArcaneCraftingTransaction;
import com.leclowndu93150.thaumaturge.api.research.scan.ScanningManager;
import com.leclowndu93150.thaumaturge.api.research.scan.ScanTarget;
import com.leclowndu93150.thaumaturge.content.item.ThaumometerItem;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.content.workbench.MenuArcaneWorkbench;
import com.leclowndu93150.thaumaturge.content.workbench.SlotCrystalEssentia;
import com.leclowndu93150.thaumaturge.content.workbench.SlotWorkbenchWand;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.codec.ByteBufCodecs;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.traverse.appliedthaumaturge.arcane.ArcaneCrafter;
import com.traverse.appliedthaumaturge.arcane.ArcaneTerminalHost;
import com.traverse.appliedthaumaturge.arcane.ArcaneTerminalAuraSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.traverse.appliedthaumaturge.part.ArcaneTerminalPart;
import com.traverse.appliedthaumaturge.wand.EntangledWands;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingService;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.menu.me.items.CraftingTermMenu;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

public class ArcaneTermMenu extends MEStorageMenu implements ICraftingGridMenu, ArcaneRecipeTarget {
    private static final ClientActionKey<Void> ACTION_STORE_GRID = new ClientActionKey<>("storeCraftingGrid");
    private static final ClientActionKey<Void> ACTION_TAKE_GRID = new ClientActionKey<>("clearToPlayer");
    private static final ClientActionKey<Long> ACTION_SCAN_ITEM = new ClientActionKey<>("scanStoredItem");
    private final ArcaneTerminalHost arcaneHost;
    private final AppEngInternalInventory arcaneInventory;
    private final ArcaneResultSlot outputSlot;

    @GuiSync(40)
    public int visCost;
    @GuiSync(41)
    public boolean paymentAvailable;
    @GuiSync(42)
    public int baseVis;
    @GuiSync(43)
    public boolean crudeCost;
    @GuiSync(44)
    public int availableVis;

    private int auraRefresh;
    private boolean lastChargingCard;
    @Nullable
    private RecipeHolder<CraftingRecipe> vanillaRecipe;

    public ArcaneTermMenu(MenuType<?> type, int id, Inventory ip, ArcaneTerminalHost host) {
        super(type, id, ip, host);
        this.arcaneHost = host;
        this.arcaneInventory = host.getArcaneInventory();
        com.traverse.appliedthaumaturge.integration.TerminalIntegration.addSlots(host, this::addSlot);

        for (int i = 0; i < ArcaneTerminalPart.GRID_SLOTS; i++) {
            addSlot(new ArcaneSlot(this, arcaneInventory, i, stack -> true), SlotSemantics.CRAFTING_GRID);
        }
        for (int i = 0; i < ArcaneTerminalPart.CRYSTAL_SLOTS; i++) {
            ResourceKey<IAspect> primal = MenuArcaneWorkbench.PRIMAL_ORDER.get(i);
            addSlot(new ArcaneSlot(this, arcaneInventory, ArcaneTerminalPart.CRYSTAL_START + i, stack -> SlotCrystalEssentia.isValidCrystal(stack, primal)),
                    ATSlotSemantics.ARCANE_CRYSTALS);
        }
        addSlot(new ArcaneSlot(this, arcaneInventory, ArcaneTerminalPart.WAND_SLOT, SlotWorkbenchWand::isUsableWand).maxStack(1), ATSlotSemantics.ARCANE_WAND);


        InternalInventory grid = arcaneInventory.getSubInventory(0, ArcaneTerminalPart.GRID_SLOTS);
        this.outputSlot = new ArcaneResultSlot(getPlayerInventory().player, getActionSource(), energySource, host.getInventory(), grid, this);
        addSlot(outputSlot, SlotSemantics.CRAFTING_RESULT);

        registerClientAction(ACTION_STORE_GRID, this::clearCraftingGrid);
        registerClientAction(ACTION_TAKE_GRID, this::clearToPlayerInventory);
        registerClientAction(ACTION_SCAN_ITEM, ByteBufCodecs.VAR_LONG, this::scanStoredItem);

        updateOutput();
    }

    public ArcaneTerminalHost getArcaneHost() {
        return arcaneHost;
    }

    public boolean canCraft() {
        return isValidMenu() && stillValid(getPlayer()) && canInteractWithGrid();
    }

    public void scanStoredItem(long serial) {
        if (isClientSide()) {
            sendClientAction(ACTION_SCAN_ITEM, serial);
            return;
        }
        if (!isValidMenu() || !stillValid(getPlayer()) || !canInteractWithGrid()
                || !(getCarried().getItem() instanceof ThaumometerItem)) {
            return;
        }
        AEKey key = getStackBySerial(serial);
        if (!(key instanceof AEItemKey item) || !isKeyVisible(item)
                || arcaneHost.getInventory().extract(item, 1, Actionable.SIMULATE, getActionSource()) < 1) {
            return;
        }
        ScanningManager.scan(getPlayer(), ScanTarget.stack(item.toStack(1)));
    }

    public void clearCraftingGrid() {
        if (isClientSide()) {
            sendClientAction(ACTION_STORE_GRID);
            return;
        }
        if (!canCraft()) {
            return;
        }
        InternalInventory grid = arcaneInventory.getSubInventory(0, ArcaneTerminalPart.CRYSTAL_START + ArcaneTerminalPart.CRYSTAL_SLOTS);
        for (int slot = 0; slot < grid.size(); slot++) {
            ItemStack stack = grid.getStackInSlot(slot);
            AEItemKey key = AEItemKey.of(stack);
            if (key != null) {
                long inserted = StorageHelper.poweredInsert(energySource, arcaneHost.getInventory(), key, stack.getCount(), getActionSource(), Actionable.MODULATE);
                grid.setItemDirect(slot, stack.copyWithCount(stack.getCount() - (int) inserted));
            }
        }
        updateOutput();
        broadcastChanges();
    }

    public void clearToPlayerInventory() {
        if (isClientSide()) {
            sendClientAction(ACTION_TAKE_GRID);
            return;
        }
        if (!isValidMenu() || !stillValid(getPlayer())) {
            return;
        }
        InternalInventory grid = arcaneInventory.getSubInventory(0, ArcaneTerminalPart.CRYSTAL_START + ArcaneTerminalPart.CRYSTAL_SLOTS);
        PlayerInternalInventory playerInventory = new PlayerInternalInventory(getPlayerInventory());
        for (int slot = 0; slot < grid.size(); slot++) {
            for (int pass = 0; pass < 2; pass++) {
                for (int destination = 0; destination < 36; destination++) {
                    int playerSlot = destination < 9 ? 8 - destination : destination;
                    if (playerInventory.getStackInSlot(playerSlot).isEmpty() == (pass == 1)) {
                        grid.setItemDirect(slot, playerInventory.getSlotInv(playerSlot).addItems(grid.getStackInSlot(slot)));
                    }
                }
            }
        }
        updateOutput();
        broadcastChanges();
    }

    public AppEngInternalInventory getArcaneInventory() {
        return arcaneInventory;
    }

    @Nullable
    public RecipeHolder<CraftingRecipe> getVanillaRecipe() {
        return vanillaRecipe;
    }

    @Override
    public void slotsChanged(Container inventory) {
        updateOutput();
    }

    void updateOutput() {
        if (isClientSide() || !(getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        ArcaneCraftingTransaction.Inspection inspection = ArcaneCrafter.inspect(player, arcaneHost, arcaneInventory);
        boolean valid = inspection != null && inspection.successful();
        vanillaRecipe = null;
        if (!valid) {
            CraftingInput input = ArcaneCrafter.prepareVanilla(arcaneInventory).input();
            vanillaRecipe = ArcaneCrafter.findVanillaRecipe(player, input);
            if (vanillaRecipe != null) {
                ItemStack output = vanillaRecipe.value().assemble(input);
                outputSlot.set(output);
                baseVis = 0;
                visCost = 0;
                crudeCost = false;
                paymentAvailable = !output.isEmpty();
                return;
            }
        }
        outputSlot.set(valid ? inspection.output() : ItemStack.EMPTY);
        baseVis = valid && inspection.requirements() != null ? inspection.requirements().baseVis() : 0;
        ArcaneCraftingTransaction.Result cost = valid ? ArcaneCrafter.previewCost(player, arcaneHost, arcaneInventory) : null;
        visCost = cost == null || cost.cost() == null ? 0 : cost.cost().auraVis();
        crudeCost = cost != null && cost.cost() != null && !cost.cost().crystalsNeeded().isEmpty();
        paymentAvailable = cost != null && cost.successful();
    }

    @Override
    public void fillFromRecipe(List<List<ItemStack>> wanted, boolean craftMissing) {
        if (isClientSide() || !canCraft()) {
            return;
        }
        MEStorage storage = arcaneHost.getInventory();
        IGridNode node = getGridNode();
        ICraftingService crafting = craftMissing && node != null && node.getGrid() != null ? node.getGrid().getCraftingService() : null;
        Map<AEItemKey, List<Integer>> toCraft = new LinkedHashMap<>();
        for (int i = 0; i < wanted.size() && i < ArcaneTerminalPart.GRID_SLOTS + ArcaneTerminalPart.CRYSTAL_SLOTS; i++) {
            List<ItemStack> candidates = wanted.get(i).stream().filter(stack -> !stack.isEmpty()).toList();
            int slot = targetSlot(i, candidates);
            int needed = requiredCount(slot, candidates);
            ItemStack current = arcaneInventory.getStackInSlot(slot);
            if (!current.isEmpty() && candidates.stream().anyMatch(c -> ItemStack.isSameItemSameComponents(c, current))) {
                if (current.getCount() < needed) {
                    ItemStack more = take(current, needed - current.getCount(), storage);
                    arcaneInventory.setItemDirect(slot, current.copyWithCount(current.getCount() + more.getCount()));
                }
                continue;
            }
            if (!current.isEmpty()) {
                arcaneInventory.setItemDirect(slot, ItemStack.EMPTY);
                returnToPlayerOrNetwork(current, storage);
            }
            boolean filled = false;
            for (ItemStack candidate : candidates) {
                ItemStack taken = take(candidate, needed, storage);
                if (!taken.isEmpty()) {
                    arcaneInventory.setItemDirect(slot, taken);
                    filled = true;
                    break;
                }
            }
            if (!filled && crafting != null) {
                for (ItemStack candidate : candidates) {
                    AEItemKey key = AEItemKey.of(candidate);
                    if (key != null && crafting.isCraftable(key)) {
                        List<Integer> slots = toCraft.computeIfAbsent(key, k -> new ArrayList<>());
                        for (int n = 0; n < needed; n++) {
                            slots.add(slot);
                        }
                        break;
                    }
                }
            }
        }
        updateOutput();
        broadcastChanges();
        if (!toCraft.isEmpty()) {
            // Opens the craft confirm screen, so this has to come last.
            startAutoCrafting(toCraft.entrySet().stream().map(e -> new AutoCraftEntry(e.getKey(), e.getValue())).toList());
        }
    }

    @Override
    public void startAutoCrafting(List<AutoCraftEntry> toCraft) {
        CraftConfirmMenu.openWithCraftingList(getActionHost(), (ServerPlayer) getPlayer(), getLocator(), toCraft);
    }

    /**
     * Client-side stock check for JEI: which recipe slots can't be filled from the grid, the network or the player,
     * split into craftable and plain missing.
     */
    public CraftingTermMenu.MissingIngredientSlots findMissingIngredients(List<List<ItemStack>> wanted) {
        Set<Integer> missing = new HashSet<>();
        Set<Integer> craftable = new HashSet<>();
        Map<AEItemKey, GridInventoryEntry> repo = new HashMap<>();
        IClientRepo clientRepo = getClientRepo();
        if (clientRepo != null) {
            for (GridInventoryEntry entry : clientRepo.getAllEntries()) {
                if (entry.getWhat() instanceof AEItemKey key) {
                    repo.put(key, entry);
                }
            }
        }
        Object2LongOpenHashMap<AEItemKey> available = new Object2LongOpenHashMap<>();
        repo.forEach((key, entry) -> available.addTo(key, entry.getStoredAmount()));
        for (int slot = 0; slot < ArcaneTerminalPart.CRYSTAL_START + ArcaneTerminalPart.CRYSTAL_SLOTS; slot++) {
            addAvailable(available, arcaneInventory.getStackInSlot(slot));
        }
        List<ItemStack> playerItems = getPlayerInventory().getNonEquipmentItems();
        for (int i = 0; i < playerItems.size(); i++) {
            if (!isPlayerInventorySlotLocked(i)) {
                addAvailable(available, playerItems.get(i));
            }
        }
        for (int i = 0; i < wanted.size() && i < ArcaneTerminalPart.GRID_SLOTS + ArcaneTerminalPart.CRYSTAL_SLOTS; i++) {
            List<ItemStack> candidates = wanted.get(i).stream().filter(stack -> !stack.isEmpty()).toList();
            if (candidates.isEmpty()) {
                continue;
            }
            int needed = requiredCount(targetSlot(i, candidates), candidates);
            boolean found = false;
            boolean canCraft = false;
            for (ItemStack candidate : candidates) {
                AEItemKey key = AEItemKey.of(candidate);
                if (key == null) {
                    continue;
                }
                if (available.getLong(key) >= needed) {
                    available.addTo(key, -needed);
                    found = true;
                    break;
                }
                GridInventoryEntry entry = repo.get(key);
                canCraft |= entry != null && entry.isCraftable();
            }
            if (!found) {
                (canCraft ? craftable : missing).add(i);
            }
        }
        return new CraftingTermMenu.MissingIngredientSlots(missing, craftable);
    }

    private static void addAvailable(Object2LongOpenHashMap<AEItemKey> available, ItemStack stack) {
        AEItemKey key = AEItemKey.of(stack);
        if (key != null) {
            available.addTo(key, stack.getCount());
        }
    }

    /**
     * Maps a JEI input slot to a terminal slot. Crystals go by aspect, because the recipe view doesn't always list
     * all six primal slots.
     */
    private static int targetSlot(int recipeSlot, List<ItemStack> candidates) {
        if (recipeSlot < ArcaneTerminalPart.GRID_SLOTS) {
            return recipeSlot;
        }
        if (!candidates.isEmpty()) {
            for (int i = 0; i < ArcaneTerminalPart.CRYSTAL_SLOTS; i++) {
                if (SlotCrystalEssentia.isValidCrystal(candidates.get(0), MenuArcaneWorkbench.PRIMAL_ORDER.get(i))) {
                    return ArcaneTerminalPart.CRYSTAL_START + i;
                }
            }
        }
        return ArcaneTerminalPart.CRYSTAL_START + recipeSlot - ArcaneTerminalPart.GRID_SLOTS;
    }

    private static int requiredCount(int slot, List<ItemStack> candidates) {
        return slot < ArcaneTerminalPart.GRID_SLOTS || candidates.isEmpty() ? 1 : Math.max(1, candidates.get(0).getCount());
    }

    private ItemStack take(ItemStack template, int amount, MEStorage storage) {
        ItemStack taken = takeFromNetwork(template, amount, storage);
        if (taken.getCount() < amount) {
            ItemStack fromPlayer = takeFromPlayer(template, amount - taken.getCount());
            if (!fromPlayer.isEmpty()) {
                taken = taken.isEmpty() ? fromPlayer : taken.copyWithCount(taken.getCount() + fromPlayer.getCount());
            }
        }
        return taken;
    }

    private ItemStack takeFromNetwork(ItemStack template, int amount, MEStorage storage) {
        AEItemKey key = AEItemKey.of(template);
        if (key == null) {
            return ItemStack.EMPTY;
        }
        long extracted = StorageHelper.poweredExtraction(energySource, storage, key, amount, getActionSource(), Actionable.MODULATE);
        return extracted <= 0 ? ItemStack.EMPTY : key.toStack((int) extracted);
    }

    private ItemStack takeFromPlayer(ItemStack template, int amount) {
        List<ItemStack> items = getPlayerInventory().getNonEquipmentItems();
        for (int i = 0; i < items.size(); i++) {
            if (isPlayerInventorySlotLocked(i)) {
                continue;
            }
            ItemStack stack = items.get(i);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, template)) {
                return stack.split(Math.min(amount, stack.getCount()));
            }
        }
        return ItemStack.EMPTY;
    }

    private void returnToPlayerOrNetwork(ItemStack stack, MEStorage storage) {
        AEItemKey key = AEItemKey.of(stack);
        long inserted = key == null ? 0 : StorageHelper.poweredInsert(energySource, storage, key, stack.getCount(), getActionSource(), Actionable.MODULATE);
        ItemStack left = stack.copyWithCount(stack.getCount() - (int) inserted);
        if (!left.isEmpty() && !getPlayerInventory().add(left)) {
            getPlayer().drop(left, false);
        }
    }

    @Override
    public void broadcastChanges() {
        if (!isClientSide()) {
            boolean wandChanged = EntangledWands.mirror(arcaneInventory.getStackInSlot(ArcaneTerminalPart.WAND_SLOT));
            if (wandChanged) {
                arcaneHost.saveArcaneInventory();
            }
            boolean chargingCard = arcaneHost.hasChargingCard();
            boolean refreshAura = auraRefresh-- <= 0 || chargingCard != lastChargingCard;
            if (refreshAura) {
                lastChargingCard = chargingCard;
                auraRefresh = 10;
                availableVis = measureAura();
            }
            if (wandChanged || refreshAura) {
                updateOutput();
            }
        }
        super.broadcastChanges();
    }

    private int measureAura() {
        Level level = getPlayer().level();
        BlockPos pos = arcaneHost.getAuraPosition();
        float total = 0;
        for (BlockPos anchor : ArcaneTerminalAuraSource.anchors(pos, arcaneHost.hasChargingCard())) {
            total += AuraHelper.getVis(level, anchor);
        }
        return (int) total;
    }

    @Override
    public InternalInventory getCraftingMatrix() {
        return arcaneInventory.getSubInventory(0, ArcaneTerminalPart.GRID_SLOTS);
    }

    public static final class ArcaneSlot extends appeng.menu.slot.AppEngSlot {
        private final ArcaneTermMenu menu;
        private final Predicate<ItemStack> filter;
        private int max = 64;

        ArcaneSlot(ArcaneTermMenu menu, InternalInventory inv, int slot, Predicate<ItemStack> filter) {
            super(inv, slot);
            this.menu = menu;
            this.filter = filter;
        }

        ArcaneSlot maxStack(int max) {
            this.max = max;
            return this;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return filter.test(stack) && super.mayPlace(stack);
        }

        @Override
        public int getMaxStackSize() {
            return Math.min(max, super.getMaxStackSize());
        }

        @Override
        public void setChanged() {
            super.setChanged();
            menu.updateOutput();
        }
    }
}
