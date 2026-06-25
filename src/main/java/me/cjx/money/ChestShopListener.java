package me.cjx.money;

import java.math.BigDecimal;
import me.cjx.core.CjxMessages;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class ChestShopListener implements Listener {
    private final MoneyPlugin plugin;
    private final ChestShopManager shopManager;

    public ChestShopListener(MoneyPlugin plugin, ChestShopManager shopManager) {
        this.plugin = plugin;
        this.shopManager = shopManager;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        ChestShop shop = shopManager.getShop(event.getClickedBlock().getLocation());
        if (shop == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() && (shop.getOwnerId().equals(player.getUniqueId()) || plugin.isAdmin(player))) {
            return;
        }
        event.setCancelled(true);
        if (shop.getOwnerId().equals(player.getUniqueId())) {
            sendShopInfo(player, shop);
            return;
        }
        if (!(event.getClickedBlock().getState() instanceof Container container)) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("That shop container is missing."));
            return;
        }
        if (shop.getType() == ShopType.BUY) {
            buyFromShop(player, shop, container.getInventory());
        } else {
            sellToShop(player, shop, container.getInventory());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        ChestShop shop = shopManager.getShop(event.getBlock().getLocation());
        if (shop == null) {
            return;
        }
        if (!shop.getOwnerId().equals(event.getPlayer().getUniqueId()) && !plugin.isAdmin(event.getPlayer())) {
            event.setCancelled(true);
            CjxMessages.warning(event.getPlayer(), "Money", CjxMessages.warningText("Only the shop owner can break this shop."));
            return;
        }
        shopManager.removeShop(event.getBlock().getLocation());
        CjxMessages.success(event.getPlayer(), "Money", CjxMessages.successText("Chest shop removed."));
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (isShopInventory(event.getSource()) || isShopInventory(event.getDestination())) {
            event.setCancelled(true);
        }
    }

    private void buyFromShop(Player buyer, ChestShop shop, Inventory inventory) {
        ItemStack item = takeOne(inventory, shop.getItem());
        if (item == null) {
            CjxMessages.warning(buyer, "Money", CjxMessages.warningText("This shop is out of stock."));
            return;
        }
        MoneyAccount owner = plugin.getStorage().touchAccount(shop.getOwnerId(), shop.getOwnerName());
        if (owner.getWalletBalance().add(shop.getPrice()).compareTo(plugin.getMaxBalance()) > 0) {
            inventory.addItem(item);
            CjxMessages.warning(buyer, "Money", CjxMessages.warningText("The shop owner cannot receive more wallet money."));
            return;
        }
        if (!plugin.getStorage().withdrawForPurchase(buyer.getUniqueId(), buyer.getName(), shop.getPrice(), "Chest shop purchase")) {
            inventory.addItem(item);
            CjxMessages.warning(buyer, "Money", CjxMessages.warningText("You do not have enough money."));
            return;
        }
        plugin.getStorage().deposit(shop.getOwnerId(), shop.getOwnerName(), shop.getPrice());
        plugin.getStorage().addHistory("shop-buy", buyer.getUniqueId(), buyer.getName(), shop.getOwnerId(),
                shop.getOwnerName(), shop.getPrice(), shop.getItem().getType().name());
        giveOrDrop(buyer, item);
        plugin.saveAfterCommand();
        CjxMessages.success(buyer, "Money", CjxMessages.successText("Bought ")
                .append(CjxMessages.value(itemName(item)))
                .append(CjxMessages.successText(" for "))
                .append(CjxMessages.value(plugin.getFormatter().format(shop.getPrice())))
                .append(CjxMessages.successText(".")));
    }

    private void sellToShop(Player seller, ChestShop shop, Inventory inventory) {
        ItemStack item = takeOne(seller.getInventory(), shop.getItem());
        if (item == null) {
            CjxMessages.warning(seller, "Money", CjxMessages.warningText("You do not have the required item."));
            return;
        }
        MoneyAccount sellerAccount = plugin.getStorage().touchAccount(seller.getUniqueId(), seller.getName());
        if (sellerAccount.getWalletBalance().add(shop.getPrice()).compareTo(plugin.getMaxBalance()) > 0) {
            giveOrDrop(seller, item);
            CjxMessages.warning(seller, "Money", CjxMessages.warningText("Your wallet cannot receive more money."));
            return;
        }
        if (!inventory.addItem(item).isEmpty()) {
            giveOrDrop(seller, item);
            CjxMessages.warning(seller, "Money", CjxMessages.warningText("That shop container is full."));
            return;
        }
        if (!plugin.getStorage().withdraw(shop.getOwnerId(), shop.getOwnerName(), shop.getPrice())) {
            inventory.removeItem(item);
            giveOrDrop(seller, item);
            CjxMessages.warning(seller, "Money", CjxMessages.warningText("The shop owner cannot afford that purchase."));
            return;
        }
        plugin.getStorage().deposit(seller.getUniqueId(), seller.getName(), shop.getPrice());
        plugin.getStorage().addHistory("shop-sell", shop.getOwnerId(), shop.getOwnerName(), seller.getUniqueId(),
                seller.getName(), shop.getPrice(), shop.getItem().getType().name());
        plugin.saveAfterCommand();
        CjxMessages.success(seller, "Money", CjxMessages.successText("Sold ")
                .append(CjxMessages.value(itemName(item)))
                .append(CjxMessages.successText(" for "))
                .append(CjxMessages.value(plugin.getFormatter().format(shop.getPrice())))
                .append(CjxMessages.successText(".")));
    }

    private ItemStack takeOne(Inventory inventory, ItemStack template) {
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType() == Material.AIR || !item.isSimilar(template)) {
                continue;
            }
            ItemStack result = item.clone();
            result.setAmount(1);
            item.setAmount(item.getAmount() - 1);
            if (item.getAmount() <= 0) {
                inventory.setItem(slot, null);
            } else {
                inventory.setItem(slot, item);
            }
            return result;
        }
        return null;
    }

    private void giveOrDrop(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
    }

    private boolean isShopInventory(Inventory inventory) {
        return inventory.getLocation() != null && shopManager.getShop(inventory.getLocation()) != null;
    }

    private void sendShopInfo(Player player, ChestShop shop) {
        CjxMessages.info(player, "Money", CjxMessages.label("Chest Shop")
                .append(CjxMessages.text(": "))
                .append(CjxMessages.value(shop.getType().name().toLowerCase()))
                .append(CjxMessages.text(" "))
                .append(CjxMessages.value(itemName(shop.getItem())))
                .append(CjxMessages.text(" for "))
                .append(CjxMessages.value(plugin.getFormatter().format(shop.getPrice()))));
    }

    private String itemName(ItemStack item) {
        return item.getType().name().toLowerCase().replace('_', ' ');
    }
}
