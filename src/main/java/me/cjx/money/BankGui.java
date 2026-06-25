package me.cjx.money;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import me.cjx.core.CjxMessages;
import me.cjx.core.gui.CjxGui;
import me.cjx.core.gui.CjxGuiItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class BankGui {
    private static final DateTimeFormatter HISTORY_DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private BankGui() {
    }

    public static void open(MoneyPlugin plugin, Player player) {
        CjxGui gui = CjxGui.create("Banker", 4).border();
        MoneyAccount account = plugin.getStorage().touchAccount(player.getUniqueId(), player.getName());
        BigDecimal projectedInterest = plugin.getFormatter().normalize(account.getBankBalance().multiply(plugin.getBankInterestRate()));
        BankTier tier = plugin.getBankTier(account.getBankTier());
        BankTier nextTier = plugin.getNextBankTier(account);

        gui.button(11, item(Material.CHEST, "Deposit Coins",
                "Current wallet: " + plugin.getFormatter().format(account.getWalletBalance()),
                "Store coins in the bank to keep",
                "them safe while adventuring.",
                "Projected interest: " + plugin.getFormatter().format(projectedInterest)), click -> openDeposit(plugin, player));
        gui.button(13, item(Material.DROPPER, "Withdraw Coins",
                "Current bank: " + plugin.getFormatter().format(account.getBankBalance()),
                "Take coins out of the bank",
                "in order to spend them."), click -> openWithdraw(plugin, player));
        gui.button(15, item(Material.MAP, "Recent Transactions",
                "View your latest bank, pay,",
                "admin, and interest activity."), click -> openHistory(plugin, player));
        gui.item(21, item(Material.BOOK, "Information",
                "Tier: " + tier.name(),
                "Wallet: " + plugin.getFormatter().format(account.getWalletBalance()),
                "Bank: " + plugin.getFormatter().format(account.getBankBalance()),
                "Bank limit: " + plugin.getFormatter().format(tier.bankLimit()),
                "Interest cap: " + plugin.getFormatter().format(tier.interestCap()),
                "Wallet death loss: " + plugin.getDeathWalletLossPercent().movePointRight(2).stripTrailingZeros().toPlainString() + "%",
                "Interest: " + plugin.getBankInterestRate().movePointRight(2).stripTrailingZeros().toPlainString()
                        + "% every configured cycle."));
        gui.button(23, item(Material.EMERALD, "Personal Bank Access",
                "Cost: " + plugin.getFormatter().format(plugin.getBankAccessCost()),
                "Lets purchases use wallet first,",
                "then bank for a temporary period."), click -> {
            if (buyAccess(plugin, player)) {
                plugin.saveAfterCommand();
                open(plugin, player);
            }
        });
        if (nextTier == null) {
            gui.item(25, item(Material.DIAMOND, "Bank Account Upgrade",
                    "Current tier: " + tier.name(),
                    "You already have the best account."));
        } else {
            gui.button(25, item(Material.DIAMOND, "Bank Account Upgrade",
                    "Current tier: " + tier.name(),
                    "Next tier: " + nextTier.name(),
                    "Cost: " + plugin.getFormatter().format(nextTier.upgradeCost()),
                    "New bank limit: " + plugin.getFormatter().format(nextTier.bankLimit())), click -> {
                if (upgradeBank(plugin, player)) {
                    plugin.saveAfterCommand();
                    open(plugin, player);
                }
            });
        }
        gui.item(31, item(Material.GOLD_INGOT, "Account Balance",
                "Wallet: " + plugin.getFormatter().format(account.getWalletBalance()),
                "Bank: " + plugin.getFormatter().format(account.getBankBalance()),
                "Total: " + plugin.getFormatter().format(account.getWalletBalance().add(account.getBankBalance()))));

        gui.open(player);
    }

    public static void openDeposit(MoneyPlugin plugin, Player player) {
        MoneyAccount account = plugin.getStorage().touchAccount(player.getUniqueId(), player.getName());
        CjxGui gui = CjxGui.create("Deposit Coins", 3).border();
        gui.button(10, item(Material.GOLD_NUGGET, "Deposit 10%",
                "Deposit " + plugin.getFormatter().format(percent(account.getWalletBalance(), "0.10"))),
                click -> depositAndRefresh(plugin, player, percent(account.getWalletBalance(), "0.10")));
        gui.button(12, item(Material.GOLD_INGOT, "Deposit 50%",
                "Deposit " + plugin.getFormatter().format(percent(account.getWalletBalance(), "0.50"))),
                click -> depositAndRefresh(plugin, player, percent(account.getWalletBalance(), "0.50")));
        gui.button(14, item(Material.GOLD_BLOCK, "Deposit All",
                "Deposit " + plugin.getFormatter().format(account.getWalletBalance())),
                click -> depositAndRefresh(plugin, player, account.getWalletBalance()));
        gui.backButton(22, click -> open(plugin, player));
        gui.open(player);
    }

    public static void openWithdraw(MoneyPlugin plugin, Player player) {
        MoneyAccount account = plugin.getStorage().touchAccount(player.getUniqueId(), player.getName());
        CjxGui gui = CjxGui.create("Withdraw Coins", 3).border();
        gui.button(10, item(Material.IRON_NUGGET, "Withdraw 10%",
                "Withdraw " + plugin.getFormatter().format(percent(account.getBankBalance(), "0.10"))),
                click -> withdrawAndRefresh(plugin, player, percent(account.getBankBalance(), "0.10")));
        gui.button(12, item(Material.IRON_INGOT, "Withdraw 50%",
                "Withdraw " + plugin.getFormatter().format(percent(account.getBankBalance(), "0.50"))),
                click -> withdrawAndRefresh(plugin, player, percent(account.getBankBalance(), "0.50")));
        gui.button(14, item(Material.IRON_BLOCK, "Withdraw All",
                "Withdraw " + plugin.getFormatter().format(account.getBankBalance())),
                click -> withdrawAndRefresh(plugin, player, account.getBankBalance()));
        gui.backButton(22, click -> open(plugin, player));
        gui.open(player);
    }

    public static void openHistory(MoneyPlugin plugin, Player player) {
        CjxGui gui = CjxGui.create("Recent Transactions", 3).border();
        List<MoneyTransaction> history = plugin.getStorage().historyFor(player.getUniqueId(), 7);
        int slot = 10;
        for (MoneyTransaction transaction : history) {
            gui.item(slot++, item(Material.PAPER, transaction.type(),
                    HISTORY_DATE.format(Instant.ofEpochMilli(transaction.createdAt())),
                    plugin.getFormatter().format(transaction.amount()),
                    transaction.fromName() + " -> " + transaction.toName(),
                    transaction.reason()));
            if (slot == 17) {
                break;
            }
        }
        if (history.isEmpty()) {
            gui.item(13, CjxGuiItem.unavailable("No Transactions"));
        }
        gui.backButton(22, click -> open(plugin, player));
        gui.open(player);
    }

    static BigDecimal percent(BigDecimal value, String percent) {
        return value.multiply(new BigDecimal(percent));
    }

    private static void depositAndRefresh(MoneyPlugin plugin, Player player, BigDecimal amount) {
        if (deposit(plugin, player, amount)) {
            plugin.saveAfterCommand();
            open(plugin, player);
        }
    }

    private static void withdrawAndRefresh(MoneyPlugin plugin, Player player, BigDecimal amount) {
        if (withdraw(plugin, player, amount)) {
            plugin.saveAfterCommand();
            open(plugin, player);
        }
    }

    private static boolean deposit(MoneyPlugin plugin, Player player, BigDecimal amount) {
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (!plugin.getStorage().moveWalletToBank(player.getUniqueId(), player.getName(), normalized)) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Could not deposit that amount."));
            return false;
        }
        CjxMessages.success(player, "Money", CjxMessages.successText("Deposited ")
                .append(CjxMessages.value(plugin.getFormatter().format(normalized)))
                .append(CjxMessages.successText(".")));
        return true;
    }

    private static boolean withdraw(MoneyPlugin plugin, Player player, BigDecimal amount) {
        BigDecimal normalized = plugin.getFormatter().normalize(amount);
        if (!plugin.getStorage().moveBankToWallet(player.getUniqueId(), player.getName(), normalized)) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Could not withdraw that amount."));
            return false;
        }
        CjxMessages.success(player, "Money", CjxMessages.successText("Withdrew ")
                .append(CjxMessages.value(plugin.getFormatter().format(normalized)))
                .append(CjxMessages.successText(".")));
        return true;
    }

    private static boolean buyAccess(MoneyPlugin plugin, Player player) {
        if (!plugin.getStorage().buyBankAccess(player.getUniqueId(), player.getName())) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("You do not have enough wallet money."));
            return false;
        }
        CjxMessages.success(player, "Money", CjxMessages.successText("Temporary bank direct spending enabled."));
        return true;
    }

    private static boolean upgradeBank(MoneyPlugin plugin, Player player) {
        BankTier next = plugin.getNextBankTier(plugin.getStorage().touchAccount(player.getUniqueId(), player.getName()));
        if (next == null) {
            CjxMessages.info(player, "Money", CjxMessages.text("Your bank account is already fully upgraded."));
            return false;
        }
        if (!plugin.getStorage().upgradeBank(player.getUniqueId(), player.getName())) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("You need ")
                    .append(CjxMessages.value(plugin.getFormatter().format(next.upgradeCost())))
                    .append(CjxMessages.warningText(" in your wallet.")));
            return false;
        }
        CjxMessages.success(player, "Money", CjxMessages.successText("Upgraded bank account to ")
                .append(CjxMessages.value(next.name()))
                .append(CjxMessages.successText(".")));
        return true;
    }

    private static ItemStack item(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(CjxMessages.itemName(name, NamedTextColor.YELLOW));
            if (lore.length > 0) {
                List<Component> loreComponents = new ArrayList<>();
                for (String line : lore) {
                    loreComponents.add(CjxMessages.text(line));
                }
                meta.lore(loreComponents);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
