package dev.aurelium.auraskills.bukkit.source;

import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.bukkit.AuraSkills;
import dev.aurelium.auraskills.common.user.User;
import dev.aurelium.auraskills.common.util.TestSession;
import org.bukkit.Material;
import org.bukkit.block.BrewingStand;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.block.BlockMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.inventory.SimpleInventoryViewMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BrewingLevelerTest {

    private ServerMock server;
    private AuraSkills plugin;
    private WorldMock world;
    private PlayerMock player;
    private User user;

    @BeforeEach
    void setUp() throws InterruptedException {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(AuraSkills.class, TestSession.create());
        server.getScheduler().performOneTick();
        world = server.addSimpleWorld("world");
        player = server.addPlayer();
        player.addAttachment(plugin, "auraskills.skill.alchemy", true);
        long deadline = System.currentTimeMillis() + 5000;
        while (!plugin.getUserManager().hasUser(player.getUniqueId()) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        server.getScheduler().performOneTick();
        user = plugin.getUser(player);
        assertTrue(plugin.getUserManager().hasUser(player.getUniqueId()));
        assertTrue(user.hasSkillPermission(Skills.ALCHEMY));
    }

    @AfterEach
    void unload() {
        MockBukkit.unmock();
    }

    @Test
    void testBrewAndTakeoutGrantsXp() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(10.0, user.getSkillXp(Skills.ALCHEMY), 0.01);

        brewer.setItem(0, potion(PotionType.AWKWARD));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(10.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testMultiStepBrewAccumulatesXpForSamePotion() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));
        brewSlot(standBlock, brewer, 0, potion(PotionType.AWKWARD), potion(PotionType.SWIFTNESS), new ItemStack(Material.SUGAR));

        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(25.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testHopperExtractionPreventsXpExploit() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);
        Inventory hopper = server.createInventory(null, InventoryType.HOPPER);

        for (int i = 0; i < 5; i++) {
            brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));
            ItemStack extracted = Objects.requireNonNull(brewer.getItem(0));
            brewer.setItem(0, null);
            server.getPluginManager().callEvent(new InventoryMoveItemEvent(brewer, extracted, hopper, false));
        }

        brewer.setItem(0, potion(PotionType.WATER));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        brewer.setItem(0, new ItemStack(Material.GLASS_BOTTLE));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(0.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testHopperExtractionPostRemovalPreventsXpExploit() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);
        Inventory hopper = server.createInventory(null, InventoryType.HOPPER);

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));
        ItemStack extracted = Objects.requireNonNull(brewer.getItem(0));
        server.getPluginManager().callEvent(new InventoryMoveItemEvent(brewer, extracted, hopper, false));
        brewer.setItem(0, null);
        server.getScheduler().performTicks(2L);

        brewer.setItem(0, potion(PotionType.WATER));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(0.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testReplacedBottleWithoutMoveEventGrantsNoXp() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));

        brewer.setItem(0, potion(PotionType.WATER));
        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(0.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testBreakingBrewingStandClearsData() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);
        assertTrue(standBlock.hasMetadata("skillsBrewingStandOwner"));

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));

        BlockBreakEvent breakEvent = new BlockBreakEvent(standBlock, player);
        server.getPluginManager().callEvent(breakEvent);
        assertFalse(standBlock.hasMetadata("skillsBrewingStandOwner"));

        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);

        assertEquals(0.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    @Test
    void testCancelledClickPreservesBrewedXp() {
        BlockMock standBlock = placeBrewingStand();
        BrewerInventory brewer = brewerInventory(standBlock);

        brewSlot(standBlock, brewer, 0, potion(PotionType.WATER), potion(PotionType.AWKWARD), new ItemStack(Material.NETHER_WART));

        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, true);
        assertEquals(0.0, user.getSkillXp(Skills.ALCHEMY), 0.01);

        clickBrewSlot(brewer, 0, InventoryAction.PICKUP_ALL, false);
        assertEquals(10.0, user.getSkillXp(Skills.ALCHEMY), 0.01);
    }

    private BlockMock placeBrewingStand() {
        BlockMock block = world.getBlockAt(world.getSpawnLocation());
        block.setType(Material.BREWING_STAND);
        BlockPlaceEvent placeEvent = new BlockPlaceEvent(
                block,
                block.getState(),
                world.getBlockAt(block.getX(), block.getY() - 1, block.getZ()),
                new ItemStack(Material.BREWING_STAND),
                player,
                true,
                EquipmentSlot.HAND
        );
        server.getPluginManager().callEvent(placeEvent);
        return block;
    }

    private BrewerInventory brewerInventory(BlockMock standBlock) {
        return ((BrewingStand) standBlock.getState()).getInventory();
    }

    private void brewSlot(BlockMock standBlock, BrewerInventory brewer, int slot, ItemStack beforeItem, ItemStack afterItem, ItemStack ingredient) {
        brewer.setItem(slot, beforeItem);
        brewer.setIngredient(ingredient);

        BrewEvent brewEvent = new BrewEvent(standBlock, brewer, List.of(afterItem), 20);
        server.getPluginManager().callEvent(brewEvent);

        brewer.setItem(slot, afterItem);
        server.getScheduler().performTicks(2L);
    }

    private void clickBrewSlot(BrewerInventory inventory, int slot, InventoryAction action, boolean cancelled) {
        InventoryView view = new SimpleInventoryViewMock(player, inventory, player.getInventory(), InventoryType.BREWING) {
            @Override
            public int convertSlot(int rawSlot) {
                return rawSlot;
            }

            @Override
            public Inventory getInventory(int rawSlot) {
                return rawSlot < inventory.getSize() ? inventory : player.getInventory();
            }
        };
        InventoryClickEvent clickEvent = new InventoryClickEvent(view, InventoryType.SlotType.CRAFTING, slot, ClickType.LEFT, action);
        clickEvent.setCancelled(cancelled);
        server.getPluginManager().callEvent(clickEvent);
    }

    private ItemStack potion(PotionType type) {
        ItemStack item = new ItemStack(Material.POTION);
        PotionMeta meta = (PotionMeta) item.getItemMeta();
        meta.setBasePotionType(type);
        item.setItemMeta(meta);
        return item;
    }

}
