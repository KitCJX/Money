package me.cjx.money;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class PlayerAccountListener implements Listener {
    private final MoneyPlugin plugin;

    public PlayerAccountListener(MoneyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getStorage().touchAccount(event.getPlayer().getUniqueId(), event.getPlayer().getName());
        plugin.saveAfterCommand();
    }
}
