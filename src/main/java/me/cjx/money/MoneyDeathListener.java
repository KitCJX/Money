package me.cjx.money;

import java.math.BigDecimal;
import me.cjx.core.CjxMessages;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public final class MoneyDeathListener implements Listener {
    private final MoneyPlugin plugin;

    public MoneyDeathListener(MoneyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        BigDecimal loss = plugin.getStorage().applyDeathPenalty(player.getUniqueId(), player.getName());
        if (loss.signum() <= 0) {
            return;
        }
        plugin.saveAfterCommand();
        CjxMessages.warning(player, "Money", CjxMessages.warningText("You lost ")
                .append(CjxMessages.value(plugin.getFormatter().format(loss)))
                .append(CjxMessages.warningText(" from your wallet.")));
    }
}
