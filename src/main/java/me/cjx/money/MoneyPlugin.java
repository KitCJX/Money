package me.cjx.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import me.cjx.core.economy.CjxEconomyService;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class MoneyPlugin extends JavaPlugin {
    private MoneyFormatter formatter;
    private MoneyStorage storage;
    private MoneyServiceImpl economyService;
    private BigDecimal initialBalance;
    private BigDecimal maxBalance;
    private BigDecimal maxTransfer;
    private BigDecimal confirmationThreshold;
    private int confirmationSeconds;
    private int topLimit;
    private int historyLimit;
    private int maxHistoryEntries;
    private BigDecimal deathWalletLossPercent;
    private BigDecimal deathWalletLossMax;
    private BigDecimal bankInterestRate;
    private BigDecimal bankInterestMax;
    private int bankInterestIntervalMinutes;
    private BigDecimal bankAccessCost;
    private long bankAccessDurationMillis;
    private List<BankTier> bankTiers;
    private BankerManager bankerManager;
    private ChestShopManager chestShopManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        formatter = new MoneyFormatter(this);
        initialBalance = formatter.normalize(readDecimal("initial-balance", "0"));
        maxBalance = formatter.normalize(readDecimal("max-balance", "999999999.99"));
        maxTransfer = formatter.normalize(readDecimal("max-transfer", "1000000.00"));
        confirmationThreshold = formatter.normalize(readDecimal("large-transfer-confirm-threshold", "10000.00"));
        confirmationSeconds = Math.max(1, getConfig().getInt("large-transfer-confirm-seconds", 15));
        topLimit = Math.max(1, getConfig().getInt("top-limit", 10));
        historyLimit = Math.max(1, getConfig().getInt("history-limit", 8));
        maxHistoryEntries = Math.max(100, getConfig().getInt("max-history-entries", 1000));
        deathWalletLossPercent = readDecimal("death-wallet-loss-percent", "0.10")
                .max(BigDecimal.ZERO).divide(BigDecimal.ONE, formatter.getDecimalPlaces() + 4, RoundingMode.HALF_UP);
        deathWalletLossMax = formatter.normalize(readDecimal("death-wallet-loss-max", "1000.00"));
        bankInterestRate = readDecimal("bank-interest-rate", "0.01")
                .max(BigDecimal.ZERO).divide(BigDecimal.ONE, formatter.getDecimalPlaces() + 4, RoundingMode.HALF_UP);
        bankInterestMax = formatter.normalize(readDecimal("bank-interest-max", "5000.00"));
        bankInterestIntervalMinutes = Math.max(1, getConfig().getInt("bank-interest-interval-minutes", 60));
        bankAccessCost = formatter.normalize(readDecimal("bank-access-cost", "100.00"));
        bankAccessDurationMillis = Math.max(1L, getConfig().getLong("bank-access-duration-minutes", 30L)) * 60_000L;
        bankTiers = loadBankTiers();

        storage = new MoneyStorage(this);
        storage.load();

        economyService = new MoneyServiceImpl(this);
        getServer().getServicesManager().register(CjxEconomyService.class, economyService, this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(new PlayerAccountListener(this), this);
        getServer().getPluginManager().registerEvents(new MoneyDeathListener(this), this);
        bankerManager = new BankerManager(this);
        bankerManager.load();
        getServer().getPluginManager().registerEvents(new BankerListener(this, bankerManager), this);
        chestShopManager = new ChestShopManager(this);
        chestShopManager.load();
        getServer().getPluginManager().registerEvents(new ChestShopListener(this, chestShopManager), this);
        startInterestTask();

        MoneyCommand commandExecutor = new MoneyCommand(this);
        PluginCommand command = getCommand("money");
        if (command != null) {
            command.setExecutor(commandExecutor);
            command.setTabCompleter(commandExecutor);
        }
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (storage != null) {
            storage.save();
        }
        if (chestShopManager != null) {
            chestShopManager.save();
        }
    }

    public MoneyFormatter getFormatter() {
        return formatter;
    }

    public MoneyStorage getStorage() {
        return storage;
    }

    public BigDecimal getInitialBalance() {
        return initialBalance;
    }

    public BigDecimal getMaxBalance() {
        return maxBalance;
    }

    public BigDecimal getMaxTransfer() {
        return maxTransfer;
    }

    public BigDecimal getConfirmationThreshold() {
        return confirmationThreshold;
    }

    public int getConfirmationSeconds() {
        return confirmationSeconds;
    }

    public int getTopLimit() {
        return topLimit;
    }

    public int getHistoryLimit() {
        return historyLimit;
    }

    public int getMaxHistoryEntries() {
        return maxHistoryEntries;
    }

    public BigDecimal getDeathWalletLossPercent() {
        return deathWalletLossPercent;
    }

    public BigDecimal getDeathWalletLossMax() {
        return deathWalletLossMax;
    }

    public BigDecimal getBankInterestRate() {
        return bankInterestRate;
    }

    public BigDecimal getBankInterestMax() {
        return bankInterestMax;
    }

    public BigDecimal getBankAccessCost() {
        return bankAccessCost;
    }

    public long getBankAccessDurationMillis() {
        return bankAccessDurationMillis;
    }

    public BankerManager getBankerManager() {
        return bankerManager;
    }

    public ChestShopManager getChestShopManager() {
        return chestShopManager;
    }

    public List<BankTier> getBankTiers() {
        return bankTiers;
    }

    public BankTier getBankTier(int index) {
        if (bankTiers.isEmpty()) {
            return new BankTier("starter", "Starter", BigDecimal.ZERO, maxBalance, bankInterestMax);
        }
        return bankTiers.get(Math.max(0, Math.min(index, bankTiers.size() - 1)));
    }

    public BankTier getNextBankTier(MoneyAccount account) {
        int next = account.getBankTier() + 1;
        return next >= bankTiers.size() ? null : bankTiers.get(next);
    }

    public boolean isAdmin(org.bukkit.command.CommandSender sender) {
        return sender.hasPermission("money.admin");
    }

    public void saveAfterCommand() {
        if (getConfig().getBoolean("save-after-command", true)) {
            storage.save();
        }
    }

    private BigDecimal readDecimal(String path, String defaultValue) {
        String value = getConfig().getString(path, defaultValue);
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            getLogger().warning("Invalid decimal value for " + path + ": " + value + ". Using " + defaultValue + ".");
            return new BigDecimal(defaultValue);
        }
    }

    private void startInterestTask() {
        long intervalTicks = bankInterestIntervalMinutes * 60L * 20L;
        getServer().getScheduler().runTaskTimer(this, () -> {
            storage.applyInterest();
            storage.save();
        }, intervalTicks, intervalTicks);
    }

    private List<BankTier> loadBankTiers() {
        List<BankTier> tiers = new ArrayList<>();
        ConfigurationSection section = getConfig().getConfigurationSection("bank-tiers");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                tiers.add(new BankTier(key,
                        section.getString(key + ".name", key),
                        formatter.normalize(readDecimal("bank-tiers." + key + ".upgrade-cost", "0")),
                        formatter.normalize(readDecimal("bank-tiers." + key + ".bank-limit", maxBalance.toPlainString())),
                        formatter.normalize(readDecimal("bank-tiers." + key + ".interest-cap", bankInterestMax.toPlainString()))));
            }
        }
        if (tiers.isEmpty()) {
            tiers.add(new BankTier("starter", "Starter", BigDecimal.ZERO, formatter.normalize(new BigDecimal("50000")), bankInterestMax));
            tiers.add(new BankTier("gold", "Gold", formatter.normalize(new BigDecimal("10000")), formatter.normalize(new BigDecimal("250000")), bankInterestMax));
        }
        return List.copyOf(tiers);
    }
}
