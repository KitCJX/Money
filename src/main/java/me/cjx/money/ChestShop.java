package me.cjx.money;

import java.math.BigDecimal;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

public final class ChestShop {
    private final UUID id;
    private final UUID ownerId;
    private final String ownerName;
    private final UUID worldId;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final ShopType type;
    private final BigDecimal price;
    private final ItemStack item;

    public ChestShop(UUID id, UUID ownerId, String ownerName, UUID worldId, String worldName, int x, int y, int z,
                     ShopType type, BigDecimal price, ItemStack item) {
        this.id = id;
        this.ownerId = ownerId;
        this.ownerName = ownerName;
        this.worldId = worldId;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.type = type;
        this.price = price;
        this.item = item.clone();
        this.item.setAmount(1);
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public ShopType getType() {
        return type;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public ItemStack getItem() {
        return item.clone();
    }

    public Location getLocation() {
        World world = worldId == null ? null : Bukkit.getWorld(worldId);
        if (world == null && worldName != null) {
            world = Bukkit.getWorld(worldName);
        }
        return world == null ? null : new Location(world, x, y, z);
    }

    public String key() {
        return worldId + ":" + x + ":" + y + ":" + z;
    }
}
