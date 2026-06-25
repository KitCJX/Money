package me.cjx.money;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

public final class ChestShopManager {
    private final MoneyPlugin plugin;
    private final File file;
    private final Map<String, ChestShop> shops = new HashMap<>();

    public ChestShopManager(MoneyPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "shops.yml");
    }

    public void load() {
        shops.clear();
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = data.getConfigurationSection("shops");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                UUID owner = UUID.fromString(section.getString(key + ".owner", ""));
                String ownerName = section.getString(key + ".owner-name", "Unknown");
                UUID worldId = parseUuid(section.getString(key + ".world-id"));
                String worldName = section.getString(key + ".world");
                int x = section.getInt(key + ".x");
                int y = section.getInt(key + ".y");
                int z = section.getInt(key + ".z");
                ShopType type = ShopType.valueOf(section.getString(key + ".type", "BUY").toUpperCase());
                BigDecimal price = new BigDecimal(section.getString(key + ".price", "0"));
                ItemStack item = section.getItemStack(key + ".item");
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                ChestShop shop = new ChestShop(id, owner, ownerName, worldId, worldName, x, y, z, type,
                        plugin.getFormatter().normalize(price), item);
                shops.put(shop.key(), shop);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Skipping invalid shop entry: " + key);
            }
        }
    }

    public void save() {
        YamlConfiguration data = new YamlConfiguration();
        ConfigurationSection section = data.createSection("shops");
        for (ChestShop shop : shops.values()) {
            Location location = shop.getLocation();
            if (location == null || location.getWorld() == null) {
                continue;
            }
            String path = shop.getId().toString();
            section.set(path + ".owner", shop.getOwnerId().toString());
            section.set(path + ".owner-name", shop.getOwnerName());
            section.set(path + ".world", location.getWorld().getName());
            section.set(path + ".world-id", location.getWorld().getUID().toString());
            section.set(path + ".x", location.getBlockX());
            section.set(path + ".y", location.getBlockY());
            section.set(path + ".z", location.getBlockZ());
            section.set(path + ".type", shop.getType().name());
            section.set(path + ".price", shop.getPrice().toPlainString());
            section.set(path + ".item", shop.getItem());
        }
        try {
            data.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save shops.yml: " + exception.getMessage());
        }
    }

    public ChestShop createShop(org.bukkit.entity.Player owner, Block block, ShopType type, BigDecimal price, ItemStack item) {
        ChestShop shop = new ChestShop(UUID.randomUUID(), owner.getUniqueId(), owner.getName(), block.getWorld().getUID(),
                block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), type,
                plugin.getFormatter().normalize(price), item);
        shops.put(shop.key(), shop);
        save();
        return shop;
    }

    public ChestShop getShop(Location location) {
        return location == null || location.getWorld() == null ? null : shops.get(key(location));
    }

    public boolean removeShop(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        ChestShop removed = shops.remove(key(location));
        if (removed != null) {
            save();
            return true;
        }
        return false;
    }

    public List<ChestShop> getShopsForOwner(UUID ownerId) {
        List<ChestShop> result = new ArrayList<>();
        for (ChestShop shop : shops.values()) {
            if (shop.getOwnerId().equals(ownerId)) {
                result.add(shop);
            }
        }
        return result;
    }

    public Collection<ChestShop> getShops() {
        return shops.values();
    }

    public String key(Location location) {
        return location.getWorld().getUID() + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            World world = Bukkit.getWorld(value);
            return world == null ? null : world.getUID();
        }
    }
}
