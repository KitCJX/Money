package me.cjx.money;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

public final class BankerManager {
    public static final String BANKER_METADATA = "cjx-money-banker";

    private final MoneyPlugin plugin;
    private final File file;
    private final List<Integer> bankerIds = new ArrayList<>();

    public BankerManager(MoneyPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "bankers.yml");
    }

    public void load() {
        bankerIds.clear();
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = data.getConfigurationSection("bankers");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                int id = section.getInt(key + ".citizens-id", -1);
                if (id >= 0 && getNpc(id) != null && !bankerIds.contains(id)) {
                    bankerIds.add(id);
                }
            }
        }

        for (NPC npc : registry()) {
            if (isBanker(npc) && !bankerIds.contains(npc.getId())) {
                bankerIds.add(npc.getId());
            }
        }
        bankerIds.removeIf(id -> getNpc(id) == null);
        bankerIds.forEach(this::spawnIfNeeded);
        save();
    }

    public void save() {
        YamlConfiguration data = new YamlConfiguration();
        ConfigurationSection section = data.createSection("bankers");
        int index = 0;
        for (Integer id : bankerIds) {
            NPC npc = getNpc(id);
            if (npc == null) {
                continue;
            }
            String path = String.valueOf(index++);
            section.set(path + ".citizens-id", id);
            Location location = npc.getStoredLocation();
            if (location != null && location.getWorld() != null) {
                section.set(path + ".world", location.getWorld().getName());
                section.set(path + ".world-id", location.getWorld().getUID().toString());
                section.set(path + ".x", location.getX());
                section.set(path + ".y", location.getY());
                section.set(path + ".z", location.getZ());
                section.set(path + ".yaw", location.getYaw());
                section.set(path + ".pitch", location.getPitch());
            }
        }
        try {
            data.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save bankers.yml: " + exception.getMessage());
        }
    }

    public void addBanker(Location location) {
        NPC npc = registry().createNPC(EntityType.PLAYER, plugin.getConfig().getString("banker.name", "Banker"));
        npc.data().setPersistent(BANKER_METADATA, true);
        npc.setProtected(true);
        npc.setUseMinecraftAI(false);
        npc.setAlwaysUseNameHologram(true);
        String skin = plugin.getConfig().getString("banker.citizens-skin", "");
        if (skin != null && !skin.isBlank()) {
            SkinTrait skinTrait = npc.getOrAddTrait(SkinTrait.class);
            skinTrait.setSkinName(skin, true);
        }
        npc.spawn(location);
        bankerIds.add(npc.getId());
        registry().saveToStore();
        save();
    }

    public boolean removeNearest(Location location) {
        NPC nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Integer id : bankerIds) {
            NPC npc = getNpc(id);
            if (npc == null || npc.getStoredLocation() == null || npc.getStoredLocation().getWorld() == null
                    || !npc.getStoredLocation().getWorld().equals(location.getWorld())) {
                continue;
            }
            double distance = npc.getStoredLocation().distanceSquared(location);
            if (distance < nearestDistance) {
                nearest = npc;
                nearestDistance = distance;
            }
        }
        if (nearest == null || nearestDistance > 100.0D) {
            return false;
        }
        bankerIds.remove(Integer.valueOf(nearest.getId()));
        nearest.destroy();
        registry().saveToStore();
        save();
        return true;
    }

    public List<Location> getBankerLocations() {
        List<Location> locations = new ArrayList<>();
        for (Integer id : bankerIds) {
            NPC npc = getNpc(id);
            if (npc != null && npc.getStoredLocation() != null) {
                locations.add(npc.getStoredLocation());
            }
        }
        return locations;
    }

    public boolean isBanker(NPC npc) {
        return npc != null && Boolean.TRUE.equals(npc.data().get(BANKER_METADATA, false));
    }

    private void spawnIfNeeded(int id) {
        NPC npc = getNpc(id);
        if (npc == null || npc.isSpawned() || npc.getStoredLocation() == null) {
            return;
        }
        npc.spawn(npc.getStoredLocation());
    }

    private NPC getNpc(int id) {
        return registry().getById(id);
    }

    private NPCRegistry registry() {
        return CitizensAPI.getNPCRegistry();
    }
}
