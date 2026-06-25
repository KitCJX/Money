package me.cjx.money;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class MoneyStorage {
    private final MoneyPlugin plugin;
    private final File balancesFile;
    private final File historyFile;
    private final Map<UUID, MoneyAccount> accounts = new HashMap<>();
    private final List<MoneyTransaction> transactions = new ArrayList<>();

    public MoneyStorage(MoneyPlugin plugin) {
        this.plugin = plugin;
        this.balancesFile = new File(plugin.getDataFolder(), "balances.yml");
        this.historyFile = new File(plugin.getDataFolder(), "transactions.yml");
    }

    public void load() {
        accounts.clear();
        loadBalances();
        loadHistory();
    }

    public void save() {
        saveBalances();
        saveHistory();
    }

    public MoneyAccount touchAccount(UUID playerId, String playerName) {
        MoneyAccount account = accounts.get(playerId);
        if (account == null) {
            account = new MoneyAccount(playerId, playerName, plugin.getInitialBalance(),
                    BigDecimal.ZERO.setScale(plugin.getFormatter().getDecimalPlaces()), 0L);
            accounts.put(playerId, account);
            return account;
        }
        account.setPlayerName(playerName);
        return account;
    }

    public BigDecimal getBalance(UUID playerId) {
        return getWalletBalance(playerId);
    }

    public BigDecimal getWalletBalance(UUID playerId) {
        MoneyAccount account = accounts.get(playerId);
        return account == null ? zero() : account.getWalletBalance();
    }

    public BigDecimal getBankBalance(UUID playerId) {
        MoneyAccount account = accounts.get(playerId);
        return account == null ? zero() : account.getBankBalance();
    }

    public BigDecimal getTotalBalance(UUID playerId) {
        MoneyAccount account = accounts.get(playerId);
        return account == null ? zero() : account.getWalletBalance().add(account.getBankBalance());
    }

    public void setBalance(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        account.setWalletBalance(clamp(plugin.getFormatter().normalize(amount)));
    }

    public void setBankBalance(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        account.setBankBalance(clampBank(account, plugin.getFormatter().normalize(amount)));
    }

    public boolean deposit(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0) {
            return false;
        }
        account.setWalletBalance(clamp(account.getWalletBalance().add(normalized)));
        return true;
    }

    public boolean depositBank(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0) {
            return false;
        }
        account.setBankBalance(clampBank(account, account.getBankBalance().add(normalized)));
        return true;
    }

    public boolean withdraw(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0 || account.getWalletBalance().compareTo(normalized) < 0) {
            return false;
        }
        account.setWalletBalance(account.getWalletBalance().subtract(normalized));
        return true;
    }

    public boolean withdrawBank(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0 || account.getBankBalance().compareTo(normalized) < 0) {
            return false;
        }
        account.setBankBalance(account.getBankBalance().subtract(normalized));
        return true;
    }

    public boolean moveWalletToBank(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0 || account.getWalletBalance().compareTo(normalized) < 0) {
            return false;
        }
        if (account.getBankBalance().add(normalized).compareTo(plugin.getBankTier(account.getBankTier()).bankLimit()) > 0) {
            return false;
        }
        account.setWalletBalance(account.getWalletBalance().subtract(normalized));
        account.setBankBalance(account.getBankBalance().add(normalized));
        addHistory("bank-deposit", playerId, playerName, null, "Bank", normalized, "Wallet to bank");
        return true;
    }

    public boolean moveBankToWallet(UUID playerId, String playerName, BigDecimal amount) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0 || account.getBankBalance().compareTo(normalized) < 0) {
            return false;
        }
        if (account.getWalletBalance().add(normalized).compareTo(plugin.getMaxBalance()) > 0) {
            return false;
        }
        account.setBankBalance(account.getBankBalance().subtract(normalized));
        account.setWalletBalance(account.getWalletBalance().add(normalized));
        addHistory("bank-withdraw", null, "Bank", playerId, playerName, normalized, "Bank to wallet");
        return true;
    }

    public boolean withdrawForPurchase(UUID playerId, String playerName, BigDecimal amount, String reason) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0) {
            return false;
        }
        if (account.getWalletBalance().compareTo(normalized) >= 0) {
            account.setWalletBalance(account.getWalletBalance().subtract(normalized));
            addHistory("purchase", playerId, playerName, null, "Server", normalized, reason);
            return true;
        }
        BigDecimal remainder = normalized.subtract(account.getWalletBalance());
        if (!account.hasBankAccess(System.currentTimeMillis()) || account.getBankBalance().compareTo(remainder) < 0) {
            return false;
        }
        account.setWalletBalance(zero());
        account.setBankBalance(account.getBankBalance().subtract(remainder));
        addHistory("purchase-bank", playerId, playerName, null, "Server", normalized, reason);
        return true;
    }

    public boolean transfer(UUID fromPlayerId, String fromPlayerName, UUID toPlayerId, String toPlayerName, BigDecimal amount) {
        if (fromPlayerId.equals(toPlayerId)) {
            return false;
        }

        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (normalized.signum() <= 0 || normalized.compareTo(plugin.getMaxTransfer()) > 0) {
            return false;
        }

        MoneyAccount from = touchAccount(fromPlayerId, fromPlayerName);
        MoneyAccount to = touchAccount(toPlayerId, toPlayerName);
        if (from.getWalletBalance().compareTo(normalized) < 0) {
            return false;
        }
        if (to.getWalletBalance().add(normalized).compareTo(plugin.getMaxBalance()) > 0) {
            return false;
        }

        from.setWalletBalance(from.getWalletBalance().subtract(normalized));
        to.setWalletBalance(to.getWalletBalance().add(normalized));
        addHistory("pay", fromPlayerId, fromPlayerName, toPlayerId, toPlayerName, normalized, "Player transfer");
        return true;
    }

    public BigDecimal applyDeathPenalty(UUID playerId, String playerName) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BigDecimal percent = plugin.getDeathWalletLossPercent();
        BigDecimal maxLoss = plugin.getDeathWalletLossMax();
        if (percent.signum() <= 0 || account.getWalletBalance().signum() <= 0) {
            return zero();
        }
        BigDecimal loss = plugin.getFormatter().normalize(account.getWalletBalance().multiply(percent));
        if (maxLoss.signum() > 0 && loss.compareTo(maxLoss) > 0) {
            loss = maxLoss;
        }
        if (loss.signum() <= 0) {
            return zero();
        }
        account.setWalletBalance(account.getWalletBalance().subtract(loss));
        addHistory("death-loss", playerId, playerName, null, "Server", loss, "Wallet death penalty");
        return loss;
    }

    public boolean buyBankAccess(UUID playerId, String playerName) {
        BigDecimal cost = plugin.getBankAccessCost();
        if (!withdraw(playerId, playerName, cost)) {
            return false;
        }
        MoneyAccount account = touchAccount(playerId, playerName);
        long now = System.currentTimeMillis();
        long base = Math.max(now, account.getBankAccessUntil());
        account.setBankAccessUntil(base + plugin.getBankAccessDurationMillis());
        addHistory("bank-access", playerId, playerName, null, "Server", cost, "Temporary bank direct pay access");
        return true;
    }

    public void applyInterest() {
        BigDecimal rate = plugin.getBankInterestRate();
        if (rate.signum() <= 0) {
            return;
        }
        for (MoneyAccount account : accounts.values()) {
            if (account.getBankBalance().signum() <= 0) {
                continue;
            }
            BigDecimal interest = plugin.getFormatter().normalize(account.getBankBalance().multiply(rate));
            BigDecimal cap = plugin.getBankTier(account.getBankTier()).interestCap();
            if (cap.signum() > 0 && interest.compareTo(cap) > 0) {
                interest = cap;
            }
            BigDecimal remainingCapacity = plugin.getBankTier(account.getBankTier()).bankLimit().subtract(account.getBankBalance());
            if (remainingCapacity.signum() <= 0) {
                continue;
            }
            if (interest.compareTo(remainingCapacity) > 0) {
                interest = plugin.getFormatter().normalize(remainingCapacity);
            }
            if (interest.signum() <= 0) {
                continue;
            }
            account.setBankBalance(clampBank(account, account.getBankBalance().add(interest)));
            addHistory("interest", null, "Bank", account.getPlayerId(), account.getPlayerName(), interest, "Bank interest");
        }
    }

    public boolean upgradeBank(UUID playerId, String playerName) {
        MoneyAccount account = touchAccount(playerId, playerName);
        BankTier next = plugin.getNextBankTier(account);
        if (next == null) {
            return false;
        }
        if (account.getWalletBalance().compareTo(next.upgradeCost()) < 0) {
            return false;
        }
        account.setWalletBalance(account.getWalletBalance().subtract(next.upgradeCost()));
        account.setBankTier(account.getBankTier() + 1);
        addHistory("bank-upgrade", playerId, playerName, null, "Bank", next.upgradeCost(), "Upgrade to " + next.name());
        return true;
    }

    public Optional<MoneyAccount> findByName(String playerName) {
        String normalized = playerName.toLowerCase(Locale.ROOT);
        return accounts.values().stream()
                .filter(account -> account.getPlayerName().toLowerCase(Locale.ROOT).equals(normalized))
                .findFirst();
    }

    public List<String> findKnownNamesStartingWith(String prefix) {
        String normalizedPrefix = prefix.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (MoneyAccount account : accounts.values()) {
            if (account.getPlayerName().toLowerCase(Locale.ROOT).startsWith(normalizedPrefix)
                    && !names.contains(account.getPlayerName())) {
                names.add(account.getPlayerName());
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    public List<MoneyAccount> topAccounts(String mode, int limit) {
        Comparator<MoneyAccount> comparator = switch (mode.toLowerCase(Locale.ROOT)) {
            case "bank" -> Comparator.comparing(MoneyAccount::getBankBalance);
            case "total" -> Comparator.comparing(account -> account.getWalletBalance().add(account.getBankBalance()));
            default -> Comparator.comparing(MoneyAccount::getWalletBalance);
        };
        return accounts.values().stream()
                .sorted(comparator.reversed())
                .limit(limit)
                .toList();
    }

    public List<MoneyTransaction> historyFor(UUID playerId, int limit) {
        return transactions.stream()
                .filter(transaction -> playerId.equals(transaction.fromId()) || playerId.equals(transaction.toId()))
                .sorted(Comparator.comparingLong(MoneyTransaction::createdAt).reversed())
                .limit(limit)
                .toList();
    }

    public Collection<MoneyAccount> getAccounts() {
        return accounts.values();
    }

    public void addHistory(String type, UUID fromId, String fromName, UUID toId, String toName, BigDecimal amount, String reason) {
        transactions.add(new MoneyTransaction(System.currentTimeMillis(), type, fromId, fromName, toId, toName,
                plugin.getFormatter().normalize(amount), reason == null || reason.isBlank() ? "No reason" : reason));
        trimHistory();
    }

    private void loadBalances() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(balancesFile);
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players == null) {
            return;
        }

        for (String key : players.getKeys(false)) {
            try {
                UUID playerId = UUID.fromString(key);
                String name = players.getString(key + ".name", "Unknown");
                BigDecimal wallet = parseDecimal(players.getString(key + ".wallet", players.getString(key + ".balance", "0")));
                BigDecimal bank = parseDecimal(players.getString(key + ".bank", "0"));
                long bankAccessUntil = players.getLong(key + ".bank-access-until", 0L);
                int bankTier = Math.max(0, players.getInt(key + ".bank-tier", 0));
                accounts.put(playerId, new MoneyAccount(playerId, name, plugin.getFormatter().normalize(wallet),
                        plugin.getFormatter().normalize(bank), bankAccessUntil, bankTier));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Skipping invalid money account id: " + key);
            }
        }
    }

    private void saveBalances() {
        YamlConfiguration data = new YamlConfiguration();
        ConfigurationSection players = data.createSection("players");
        for (MoneyAccount account : accounts.values()) {
            String key = account.getPlayerId().toString();
            players.set(key + ".name", account.getPlayerName());
            players.set(key + ".wallet", account.getWalletBalance().toPlainString());
            players.set(key + ".bank", account.getBankBalance().toPlainString());
            players.set(key + ".bank-access-until", account.getBankAccessUntil());
            players.set(key + ".bank-tier", account.getBankTier());
        }

        try {
            data.save(balancesFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save balances.yml: " + exception.getMessage());
        }
    }

    private void loadHistory() {
        transactions.clear();
        YamlConfiguration data = YamlConfiguration.loadConfiguration(historyFile);
        ConfigurationSection section = data.getConfigurationSection("transactions");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection item = section.getConfigurationSection(key);
            if (item == null) {
                continue;
            }
            transactions.add(new MoneyTransaction(
                    item.getLong("created-at", Instant.now().toEpochMilli()),
                    item.getString("type", "unknown"),
                    parseUuid(item.getString("from-id")),
                    item.getString("from-name", "Server"),
                    parseUuid(item.getString("to-id")),
                    item.getString("to-name", "Server"),
                    parseDecimal(item.getString("amount", "0")),
                    item.getString("reason", "No reason")));
        }
        trimHistory();
    }

    private void saveHistory() {
        YamlConfiguration data = new YamlConfiguration();
        ConfigurationSection section = data.createSection("transactions");
        List<MoneyTransaction> newestFirst = transactions.stream()
                .sorted(Comparator.comparingLong(MoneyTransaction::createdAt).reversed())
                .limit(plugin.getMaxHistoryEntries())
                .toList();
        int index = 0;
        for (MoneyTransaction transaction : newestFirst) {
            String path = String.valueOf(index++);
            section.set(path + ".created-at", transaction.createdAt());
            section.set(path + ".type", transaction.type());
            section.set(path + ".from-id", transaction.fromId() == null ? null : transaction.fromId().toString());
            section.set(path + ".from-name", transaction.fromName());
            section.set(path + ".to-id", transaction.toId() == null ? null : transaction.toId().toString());
            section.set(path + ".to-name", transaction.toName());
            section.set(path + ".amount", transaction.amount().toPlainString());
            section.set(path + ".reason", transaction.reason());
        }

        try {
            data.save(historyFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save transactions.yml: " + exception.getMessage());
        }
    }

    private void trimHistory() {
        int max = plugin.getMaxHistoryEntries();
        if (transactions.size() <= max) {
            return;
        }
        transactions.sort(Comparator.comparingLong(MoneyTransaction::createdAt).reversed());
        transactions.subList(max, transactions.size()).clear();
    }

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private BigDecimal parseDecimal(String value) {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            return BigDecimal.ZERO;
        }
    }

    private BigDecimal clamp(BigDecimal amount) {
        if (amount.signum() < 0) {
            return zero();
        }
        if (amount.compareTo(plugin.getMaxBalance()) > 0) {
            return plugin.getMaxBalance();
        }
        return amount;
    }

    private BigDecimal clampBank(MoneyAccount account, BigDecimal amount) {
        BigDecimal clamped = clamp(amount);
        BigDecimal limit = plugin.getBankTier(account.getBankTier()).bankLimit();
        if (clamped.compareTo(limit) > 0) {
            return limit;
        }
        return clamped;
    }

    private BigDecimal zero() {
        return BigDecimal.ZERO.setScale(plugin.getFormatter().getDecimalPlaces());
    }
}
