package dev.aurelium.auraskills.bukkit.source;

import dev.aurelium.auraskills.api.skill.Skill;
import dev.aurelium.auraskills.api.source.SkillSource;
import dev.aurelium.auraskills.api.source.type.BrewingXpSource;
import dev.aurelium.auraskills.bukkit.AuraSkills;
import dev.aurelium.auraskills.bukkit.region.BukkitBlock;
import dev.aurelium.auraskills.bukkit.util.ItemUtils;
import dev.aurelium.auraskills.common.region.BlockPosition;
import dev.aurelium.auraskills.common.source.SourceTypes;
import dev.aurelium.auraskills.common.user.User;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class BrewingLeveler extends SourceLeveler {

    private final Map<BlockPosition, BrewingStandData> brewingStands;

    public BrewingLeveler(AuraSkills plugin) {
        super(plugin, SourceTypes.BREWING);
        this.brewingStands = new ConcurrentHashMap<>();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBrew(BrewEvent event) {
        if (disabled()) return;
        ItemStack ingredient = event.getContents().getIngredient();
        if (ingredient == null) return;

        SkillSource<BrewingXpSource> skillSource = getSource(ingredient);
        if (skillSource == null) return;

        BrewingXpSource source = skillSource.source();
        Skill skill = skillSource.skill();

        if (source.getTrigger() == BrewingXpSource.BrewTriggers.TAKEOUT) {
            checkBrewedSlots(event);
        } else if (source.getTrigger() == BrewingXpSource.BrewTriggers.BREW) {
            if (!event.getBlock().hasMetadata("skillsBrewingStandOwner")) return;

            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(UUID.fromString(event.getBlock().getMetadata("skillsBrewingStandOwner").get(0).asString()));
            if (!offlinePlayer.isOnline()) {
                return;
            }

            Player player = offlinePlayer.getPlayer();
            if (player == null) return;

            User user = plugin.getUserManager().getUser(player);

            if (failsChecks(event, player, event.getBlock().getLocation(), skill)) return;

            plugin.getLevelManager().addXp(user, skill, source, source.getXp());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTakePotionOut(InventoryClickEvent event) {
        if (disabled()) return;
        Inventory inventory = event.getClickedInventory();
        if (inventory == null) return;
        if (inventory.getType() != InventoryType.BREWING && !(inventory instanceof BrewerInventory)) return;

        int slot = event.getSlot();
        if (slot < 0 || slot > 2) return;

        Location location = inventory.getLocation();
        if (location == null) return;
        BrewingStandData standData = brewingStands.get(BukkitBlock.from(location.getBlock()));
        if (standData == null) return;

        InventoryAction action = event.getAction();
        if (action == InventoryAction.PLACE_ALL || action == InventoryAction.PLACE_ONE || action == InventoryAction.PLACE_SOME) {
            if (!event.isCancelled()) {
                standData.getSlot(slot).reset();
            }
            return;
        }
        if (action != InventoryAction.PICKUP_ALL && action != InventoryAction.PICKUP_HALF && action != InventoryAction.PICKUP_SOME
                && action != InventoryAction.PICKUP_ONE && action != InventoryAction.MOVE_TO_OTHER_INVENTORY && action != InventoryAction.HOTBAR_SWAP
                && action != InventoryAction.HOTBAR_MOVE_AND_READD && action != InventoryAction.SWAP_WITH_CURSOR
                && action != InventoryAction.DROP_ALL_SLOT && action != InventoryAction.DROP_ONE_SLOT) {
            return;
        }
        ItemStack item = event.getCurrentItem();
        if (item == null || item.getType() == Material.AIR) return;

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY && ItemUtils.isInventoryFull(player)) return;

        BrewingSlot brewingSlot = standData.getSlot(slot);
        List<ItemStack> ingredients;
        synchronized (brewingSlot) {
            if (!brewingSlot.isBrewed()) return;
            ItemStack brewedItem = brewingSlot.getBrewedItem();
            if (brewedItem != null && !item.isSimilar(brewedItem)) {
                if (!event.isCancelled()) {
                    brewingSlot.reset();
                }
                return;
            }
            ingredients = new ArrayList<>(brewingSlot.getIngredients());
            if (ingredients.isEmpty()) return;
        }

        List<SkillSource<BrewingXpSource>> sources = getSources(ingredients);
        Map<Skill, Double> totalXpMap = new ConcurrentHashMap<>();

        for (SkillSource<BrewingXpSource> skillSource : sources) {
            if (skillSource == null) {
                if (!event.isCancelled()) {
                    brewingSlot.reset();
                }
                return;
            }

            BrewingXpSource source = skillSource.source();
            Skill skill = skillSource.skill();

            if (failsChecks(event, player, location, skill)) {
                if (!event.isCancelled()) {
                    brewingSlot.reset();
                }
                return;
            }

            totalXpMap.put(skill, totalXpMap.getOrDefault(skill, 0.0) + source.getXp());
        }

        brewingSlot.reset();

        User user = plugin.getUser(player);
        for (Skill skill : totalXpMap.keySet()) {
            plugin.getLevelManager().addXp(user, skill, sources.get(0).source(), totalXpMap.getOrDefault(skill, 0.0));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (disabled()) return;
        Inventory source = event.getSource();
        if (source.getType() != InventoryType.BREWING && !(source instanceof BrewerInventory)) return;

        Location location = source.getLocation();
        if (location == null) return;
        BlockPosition pos = BukkitBlock.from(location.getBlock());
        BrewingStandData standData = brewingStands.get(pos);
        if (standData == null) return;

        clearMovedSlots(source, standData);
        // Handle servers/plugins that remove the item from the source inventory after firing InventoryMoveItemEvent
        plugin.getScheduler().scheduleAtLocation(location, () -> {
            BrewingStandData currentData = brewingStands.get(pos);
            if (currentData == null) return;
            if (location.getBlock().getState() instanceof BrewingStand brewingStand) {
                clearMovedSlots(brewingStand.getInventory(), currentData);
            }
        }, 50, TimeUnit.MILLISECONDS);
    }

    private void clearMovedSlots(Inventory inventory, BrewingStandData standData) {
        for (int i = 0; i < 3; i++) {
            BrewingSlot slot = standData.getSlot(i);
            synchronized (slot) {
                if (!slot.isBrewed()) continue;
                ItemStack current = inventory.getItem(i);
                if (current == null || current.getType() == Material.AIR
                        || (slot.getBrewedItem() != null && !slot.getBrewedItem().isSimilar(current))) {
                    slot.reset();
                }
            }
        }
    }

    private void checkBrewedSlots(BrewEvent event) {
        BrewerInventory before = event.getContents();
        ItemStack ingredient = before.getIngredient();
        if (ingredient == null) return;
        ItemStack clonedIngredient = ingredient.clone();
        ItemStack[] beforeItems = new ItemStack[3];
        for (int i = 0; i < 3; i++) {
            ItemStack slotItem = before.getItem(i);
            if (slotItem != null) {
                beforeItems[i] = slotItem.clone();
            }
        }
        plugin.getScheduler().scheduleAtLocation(event.getBlock().getLocation(), () -> {
            BlockState blockState = event.getBlock().getState();
            if (blockState instanceof BrewingStand brewingStand) {
                BrewerInventory after = brewingStand.getInventory();
                ItemStack[] afterItems = Arrays.copyOf(after.getContents(), 3);
                BlockPosition pos = BukkitBlock.from(event.getBlock());
                BrewingStandData standData = getBrewingStandData(clonedIngredient, beforeItems, afterItems, pos);
                brewingStands.put(pos, standData);
            }
        }, 50, TimeUnit.MILLISECONDS);
    }

    @NotNull
    private BrewingStandData getBrewingStandData(ItemStack ingredient, ItemStack[] beforeItems, ItemStack[] afterItems, BlockPosition pos) {
        BrewingStandData standData = brewingStands.getOrDefault(pos, new BrewingStandData());
        for (int i = 0; i < 3; i++) {
            ItemStack beforeItem = beforeItems[i];
            ItemStack afterItem = afterItems[i];
            if (beforeItem != null && beforeItem.getType() != Material.AIR && afterItem != null && afterItem.getType() != Material.AIR) {
                if (!beforeItem.equals(afterItem)) {
                    BrewingSlot slot = standData.getSlot(i);
                    synchronized (slot) {
                        if (slot.isBrewed() && slot.getBrewedItem() != null && !slot.getBrewedItem().isSimilar(beforeItem)) {
                            slot.reset();
                        }
                        slot.setBrewed(true);
                        slot.setBrewedItem(afterItem.clone());
                        if (slot.getIngredients().size() < 5) {
                            slot.addIngredient(ingredient);
                        }
                    }
                }
            }
        }
        return standData;
    }

    // Marks brewing stand as owned by player when placed
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrewingStandPlace(BlockPlaceEvent event) {
        if (disabled()) return;
        Block block = event.getBlock();
        if (block.getType() != Material.BREWING_STAND) {
            return;
        }
        block.setMetadata("skillsBrewingStandOwner", new FixedMetadataValue(plugin, event.getPlayer().getUniqueId()));
    }

    // Un-marks brewing stand as owned by player when broken
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrewingStandBreak(BlockBreakEvent event) {
        if (disabled()) return;
        Block block = event.getBlock();
        if (block.getType() != Material.BREWING_STAND) {
            return;
        }
        if (event.getBlock().hasMetadata("skillsBrewingStandOwner")) {
            event.getBlock().removeMetadata("skillsBrewingStandOwner", plugin);
        }
        brewingStands.remove(BukkitBlock.from(event.getBlock()));
    }

    // Marks brewing stand as owned by player when opened if unclaimed
    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (disabled()) return;
        Inventory inventory = event.getInventory();
        if (!inventory.getType().equals(InventoryType.BREWING)) {
            return;
        }
        if (inventory.getHolder() == null) {
            return;
        }
        if (inventory.getLocation() == null) {
            return;
        }
        Block block = inventory.getLocation().getBlock();
        if (!block.hasMetadata("skillsBrewingStandOwner")) {
            block.setMetadata("skillsBrewingStandOwner", new FixedMetadataValue(plugin, event.getPlayer().getUniqueId()));
        }
    }

    @Nullable
    private SkillSource<BrewingXpSource> getSource(ItemStack item) {
        for (SkillSource<BrewingXpSource> entry : plugin.getSkillManager().getSourcesOfType(BrewingXpSource.class)) {
            if (plugin.getItemRegistry().passesFilter(item, entry.source().getIngredients())) {
                return entry;
            }
        }
        return null;
    }

    private List<SkillSource<BrewingXpSource>> getSources(List<ItemStack> items) {
        return items.stream().map(this::getSource).collect(Collectors.toList());
    }

    public static class BrewingStandData {

        private final Map<Integer, BrewingSlot> slots;

        public BrewingStandData() {
            this.slots = new ConcurrentHashMap<>();
        }

        public BrewingSlot getSlot(int slot) {
            return slots.computeIfAbsent(slot, s -> new BrewingSlot());
        }

    }

    public static class BrewingSlot {

        private boolean brewed;
        @Nullable
        private ItemStack brewedItem;
        private final List<ItemStack> ingredients;

        public BrewingSlot() {
            this.brewed = false;
            this.ingredients = new ArrayList<>();
        }

        public synchronized boolean isBrewed() {
            return brewed;
        }

        public synchronized void setBrewed(boolean brewed) {
            this.brewed = brewed;
        }

        @Nullable
        public synchronized ItemStack getBrewedItem() {
            return brewedItem;
        }

        public synchronized void setBrewedItem(@Nullable ItemStack brewedItem) {
            this.brewedItem = brewedItem;
        }

        public synchronized List<ItemStack> getIngredients() {
            return ingredients;
        }

        public synchronized void addIngredient(ItemStack item) {
            this.ingredients.add(item);
        }

        public synchronized void resetIngredients() {
            this.ingredients.clear();
        }

        public synchronized void reset() {
            this.brewed = false;
            this.brewedItem = null;
            this.ingredients.clear();
        }

    }

}
