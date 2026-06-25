package me.cjx.money;

import net.citizensnpcs.api.event.NPCRightClickEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public final class BankerListener implements Listener {
    private final MoneyPlugin plugin;
    private final BankerManager bankerManager;

    public BankerListener(MoneyPlugin plugin, BankerManager bankerManager) {
        this.plugin = plugin;
        this.bankerManager = bankerManager;
    }

    @EventHandler
    public void onNpcRightClick(NPCRightClickEvent event) {
        if (!bankerManager.isBanker(event.getNPC())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getClicker();
        BankGui.open(plugin, player);
    }
}
