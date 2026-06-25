package me.cjx.money;

import java.math.BigDecimal;
import java.util.UUID;
import me.cjx.core.economy.CjxEconomyService;

public final class MoneyServiceImpl implements CjxEconomyService {
    private final MoneyPlugin plugin;

    public MoneyServiceImpl(MoneyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public BigDecimal getBalance(UUID playerId) {
        return plugin.getStorage().getBalance(playerId);
    }

    @Override
    public void setBalance(UUID playerId, String playerName, BigDecimal amount) {
        plugin.getStorage().setBalance(playerId, playerName, amount);
        plugin.saveAfterCommand();
    }

    @Override
    public boolean deposit(UUID playerId, String playerName, BigDecimal amount) {
        boolean result = plugin.getStorage().deposit(playerId, playerName, amount);
        plugin.saveAfterCommand();
        return result;
    }

    @Override
    public boolean withdraw(UUID playerId, String playerName, BigDecimal amount) {
        boolean result = plugin.getStorage().withdraw(playerId, playerName, amount);
        plugin.saveAfterCommand();
        return result;
    }

    @Override
    public boolean withdrawForPurchase(UUID playerId, String playerName, BigDecimal amount, String reason) {
        boolean result = plugin.getStorage().withdrawForPurchase(playerId, playerName, amount, reason);
        plugin.saveAfterCommand();
        return result;
    }

    @Override
    public boolean transfer(UUID fromPlayerId, String fromPlayerName, UUID toPlayerId, String toPlayerName, BigDecimal amount) {
        boolean result = plugin.getStorage().transfer(fromPlayerId, fromPlayerName, toPlayerId, toPlayerName, amount);
        plugin.saveAfterCommand();
        return result;
    }

    @Override
    public String format(BigDecimal amount) {
        return plugin.getFormatter().format(amount);
    }
}
