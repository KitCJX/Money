package me.cjx.money;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import me.cjx.core.CjxMessages;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class MoneyCommand implements CommandExecutor, TabCompleter {
    private static final DateTimeFormatter HISTORY_DATE = DateTimeFormatter.ofPattern("MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private final MoneyPlugin plugin;
    private final Map<UUID, PendingTransfer> pendingTransfers = new HashMap<>();

    public MoneyCommand(MoneyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (label.equalsIgnoreCase("pay")) {
            if (args.length < 2) {
                sendPayUsage(sender);
                return true;
            }
            handlePay(sender, args[0], args[1]);
            return true;
        }
        if (label.equalsIgnoreCase("bal") || label.equalsIgnoreCase("balance")) {
            handleBalanceAlias(sender, args);
            return true;
        }

        if (args.length == 0) {
            handleOwnBalance(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "balance", "bal" -> handleBalance(sender, args);
            case "pay", "transfer", "send" -> {
                if (args.length < 3) {
                    sendPayUsage(sender);
                    return true;
                }
                handlePay(sender, args[1], args[2]);
            }
            case "history" -> handleHistory(sender, args);
            case "top" -> handleTop(sender, args);
            case "bank" -> handleBank(sender, args);
            case "shop" -> handleShop(sender, args);
            case "banker" -> handleBanker(sender, args);
            case "admin" -> handleAdmin(sender, args);
            default -> sendUsage(sender);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (alias.equalsIgnoreCase("pay")) {
            return args.length == 1 ? completeKnownAndOnlineNames(args[0]) : List.of();
        }
        if (alias.equalsIgnoreCase("bal") || alias.equalsIgnoreCase("balance")) {
            return args.length == 1 && sender.hasPermission("money.balance.others") ? completeKnownAndOnlineNames(args[0]) : List.of();
        }

        if (args.length == 1) {
            List<String> values = new ArrayList<>();
            addIfStartsWith(values, "balance", args[0]);
            addIfStartsWith(values, "pay", args[0]);
            addIfStartsWith(values, "history", args[0]);
            addIfStartsWith(values, "top", args[0]);
            addIfStartsWith(values, "bank", args[0]);
            addIfStartsWith(values, "shop", args[0]);
            if (plugin.isAdmin(sender)) {
                addIfStartsWith(values, "banker", args[0]);
                addIfStartsWith(values, "admin", args[0]);
            }
            return values;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("balance") || args[0].equalsIgnoreCase("history"))
                && sender.hasPermission("money.balance.others")) {
            return completeKnownAndOnlineNames(args[1]);
        }
        if (args.length == 2 && isPayCommand(args[0])) {
            return completeKnownAndOnlineNames(args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            return completeFixed(args[1], "wallet", "bank", "total");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("bank")) {
            return completeFixed(args[1], "deposit", "withdraw", "access", "upgrade", "gui");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("shop")) {
            return completeFixed(args[1], "create", "remove", "info", "list");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("shop") && args[1].equalsIgnoreCase("create")) {
            return completeFixed(args[2], "buy", "sell");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("banker") && plugin.isAdmin(sender)) {
            return completeFixed(args[1], "spawn", "remove", "list");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("admin") && plugin.isAdmin(sender)) {
            return completeFixed(args[1], "set", "add", "remove", "reset", "bankset", "bankadd", "bankremove", "bankreset");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("admin") && plugin.isAdmin(sender)) {
            return completeKnownAndOnlineNames(args[2]);
        }
        return List.of();
    }

    private void handleOwnBalance(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sendUsage(sender);
            return;
        }
        if (!sender.hasPermission("money.balance")) {
            sendNoPermission(sender);
            return;
        }

        MoneyAccount account = plugin.getStorage().touchAccount(player.getUniqueId(), player.getName());
        sendBalance(sender, account);
    }

    private void handleBalance(CommandSender sender, String[] args) {
        if (args.length == 1) {
            handleOwnBalance(sender);
            return;
        }
        if (!sender.hasPermission("money.balance.others") && !plugin.isAdmin(sender)) {
            sendNoPermission(sender);
            return;
        }

        Optional<ResolvedAccount> target = resolveKnownOrOnline(args[1]);
        if (target.isEmpty()) {
            sendUnknownPlayer(sender, args[1]);
            return;
        }
        sendBalance(sender, plugin.getStorage().touchAccount(target.get().playerId(), target.get().name()));
    }

    private void handleBalanceAlias(CommandSender sender, String[] args) {
        if (args.length == 0) {
            handleOwnBalance(sender);
            return;
        }
        handleBalance(sender, new String[] {"balance", args[0]});
    }

    private void handlePay(CommandSender sender, String targetName, String amountText) {
        if (!(sender instanceof Player player)) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Only players can transfer money."));
            return;
        }
        if (!sender.hasPermission("money.pay")) {
            sendNoPermission(sender);
            return;
        }

        Optional<ResolvedAccount> target = resolveKnownOrOnline(targetName);
        if (target.isEmpty()) {
            sendUnknownPlayer(sender, targetName);
            return;
        }
        if (target.get().playerId().equals(player.getUniqueId())) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("You cannot transfer money to yourself."));
            return;
        }

        BigDecimal amount = parsePositiveAmount(sender, amountText);
        if (amount == null) {
            return;
        }
        if (amount.compareTo(plugin.getMaxTransfer()) > 0) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Maximum transfer is ")
                    .append(CjxMessages.value(plugin.getFormatter().format(plugin.getMaxTransfer())))
                    .append(CjxMessages.warningText(".")));
            return;
        }
        if (requiresConfirmation(player, target.get(), amount)) {
            return;
        }

        boolean transferred = plugin.getStorage().transfer(player.getUniqueId(), player.getName(),
                target.get().playerId(), target.get().name(), amount);
        if (!transferred) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Transfer failed. Check your wallet balance and the target balance limit."));
            return;
        }
        pendingTransfers.remove(player.getUniqueId());
        plugin.saveAfterCommand();

        CjxMessages.success(sender, "Money", CjxMessages.successText("Sent ")
                .append(CjxMessages.value(plugin.getFormatter().format(amount)))
                .append(CjxMessages.successText(" to "))
                .append(CjxMessages.value(target.get().name()))
                .append(CjxMessages.successText(".")));
        Player onlineTarget = Bukkit.getPlayer(target.get().playerId());
        if (onlineTarget != null) {
            CjxMessages.info(onlineTarget, "Money", CjxMessages.value(player.getName())
                    .append(CjxMessages.text(" sent you "))
                    .append(CjxMessages.value(plugin.getFormatter().format(amount)))
                    .append(CjxMessages.text(".")));
        }
    }

    private void handleHistory(CommandSender sender, String[] args) {
        ResolvedAccount target;
        if (args.length >= 2) {
            if (!sender.hasPermission("money.history.others") && !plugin.isAdmin(sender)) {
                sendNoPermission(sender);
                return;
            }
            Optional<ResolvedAccount> resolved = resolveKnownOrOnline(args[1]);
            if (resolved.isEmpty()) {
                sendUnknownPlayer(sender, args[1]);
                return;
            }
            target = resolved.get();
        } else if (sender instanceof Player player) {
            target = new ResolvedAccount(player.getUniqueId(), player.getName());
        } else {
            sendUsage(sender);
            return;
        }

        List<MoneyTransaction> history = plugin.getStorage().historyFor(target.playerId(), plugin.getHistoryLimit());
        if (history.isEmpty()) {
            CjxMessages.info(sender, "Money", CjxMessages.text("No transaction history for ")
                    .append(CjxMessages.value(target.name()))
                    .append(CjxMessages.text(".")));
            return;
        }
        CjxMessages.info(sender, "Money", CjxMessages.label("History")
                .append(CjxMessages.text(": "))
                .append(CjxMessages.value(target.name())));
        for (MoneyTransaction transaction : history) {
            CjxMessages.info(sender, "Money", CjxMessages.value(HISTORY_DATE.format(Instant.ofEpochMilli(transaction.createdAt())))
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.label(transaction.type()))
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.value(plugin.getFormatter().format(transaction.amount())))
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.value(transaction.fromName()))
                    .append(CjxMessages.text(" -> "))
                    .append(CjxMessages.value(transaction.toName()))
                    .append(CjxMessages.text(" ("))
                    .append(CjxMessages.value(transaction.reason()))
                    .append(CjxMessages.text(")")));
        }
    }

    private void handleTop(CommandSender sender, String[] args) {
        String mode = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "wallet";
        if (!mode.equals("wallet") && !mode.equals("bank") && !mode.equals("total")) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Use wallet, bank, or total."));
            return;
        }
        List<MoneyAccount> accounts = plugin.getStorage().topAccounts(mode, plugin.getTopLimit());
        if (accounts.isEmpty()) {
            CjxMessages.info(sender, "Money", CjxMessages.text("No money accounts yet."));
            return;
        }
        CjxMessages.info(sender, "Money", CjxMessages.label("Top " + mode));
        int rank = 1;
        for (MoneyAccount account : accounts) {
            BigDecimal amount = switch (mode) {
                case "bank" -> account.getBankBalance();
                case "total" -> account.getWalletBalance().add(account.getBankBalance());
                default -> account.getWalletBalance();
            };
            CjxMessages.info(sender, "Money", CjxMessages.value("#" + rank++)
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.label(account.getPlayerName()))
                    .append(CjxMessages.text(": "))
                    .append(CjxMessages.value(plugin.getFormatter().format(amount))));
        }
    }

    private void handleBank(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Only players can use bank commands."));
            return;
        }
        if (!sender.hasPermission("money.bank")) {
            sendNoPermission(sender);
            return;
        }
        if (args.length == 1 || args[1].equalsIgnoreCase("gui")) {
            BankGui.open(plugin, player);
            return;
        }
        if (args[1].equalsIgnoreCase("access")) {
            if (!plugin.getStorage().buyBankAccess(player.getUniqueId(), player.getName())) {
                CjxMessages.warning(player, "Money", CjxMessages.warningText("You need ")
                        .append(CjxMessages.value(plugin.getFormatter().format(plugin.getBankAccessCost())))
                        .append(CjxMessages.warningText(" in your wallet.")));
                return;
            }
            plugin.saveAfterCommand();
            CjxMessages.success(player, "Money", CjxMessages.successText("Temporary bank direct spending enabled."));
            return;
        }
        if (args[1].equalsIgnoreCase("upgrade")) {
            BankTier next = plugin.getNextBankTier(plugin.getStorage().touchAccount(player.getUniqueId(), player.getName()));
            if (next == null) {
                CjxMessages.info(player, "Money", CjxMessages.text("Your bank account is already fully upgraded."));
                return;
            }
            if (!plugin.getStorage().upgradeBank(player.getUniqueId(), player.getName())) {
                CjxMessages.warning(player, "Money", CjxMessages.warningText("You need ")
                        .append(CjxMessages.value(plugin.getFormatter().format(next.upgradeCost())))
                        .append(CjxMessages.warningText(" in your wallet.")));
                return;
            }
            plugin.saveAfterCommand();
            CjxMessages.success(player, "Money", CjxMessages.successText("Upgraded bank account to ")
                    .append(CjxMessages.value(next.name()))
                    .append(CjxMessages.successText(".")));
            return;
        }
        if (args.length < 3) {
            sendBankUsage(sender);
            return;
        }
        BigDecimal amount = parseBankAmount(player, args[2], args[1].equalsIgnoreCase("deposit"));
        if (amount == null) {
            return;
        }
        boolean changed;
        if (args[1].equalsIgnoreCase("deposit")) {
            changed = plugin.getStorage().moveWalletToBank(player.getUniqueId(), player.getName(), amount);
        } else if (args[1].equalsIgnoreCase("withdraw")) {
            changed = plugin.getStorage().moveBankToWallet(player.getUniqueId(), player.getName(), amount);
        } else {
            sendBankUsage(sender);
            return;
        }
        if (!changed) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Bank operation failed."));
            return;
        }
        plugin.saveAfterCommand();
        CjxMessages.success(sender, "Money", CjxMessages.successText("Bank operation completed."));
    }

    private void handleBanker(CommandSender sender, String[] args) {
        if (!plugin.isAdmin(sender)) {
            sendNoPermission(sender);
            return;
        }
        if (args.length < 2) {
            CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                    .append(CjxMessages.value("/money banker <spawn|remove|list>")));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "spawn" -> {
                if (!(sender instanceof Player player)) {
                    CjxMessages.warning(sender, "Money", CjxMessages.warningText("Only players can spawn bankers."));
                    return;
                }
                plugin.getBankerManager().addBanker(player.getLocation());
                CjxMessages.success(sender, "Money", CjxMessages.successText("Banker spawned."));
            }
            case "remove" -> {
                if (!(sender instanceof Player player)) {
                    CjxMessages.warning(sender, "Money", CjxMessages.warningText("Only players can remove nearby bankers."));
                    return;
                }
                if (plugin.getBankerManager().removeNearest(player.getLocation())) {
                    CjxMessages.success(sender, "Money", CjxMessages.successText("Nearest banker removed."));
                } else {
                    CjxMessages.warning(sender, "Money", CjxMessages.warningText("No banker within 10 blocks."));
                }
            }
            case "list" -> {
                List<Location> locations = plugin.getBankerManager().getBankerLocations();
                CjxMessages.info(sender, "Money", CjxMessages.label("Bankers")
                        .append(CjxMessages.text(": "))
                        .append(CjxMessages.value(String.valueOf(locations.size()))));
                for (Location location : locations) {
                    CjxMessages.info(sender, "Money", CjxMessages.value(location.getWorld() == null ? "unknown" : location.getWorld().getName())
                            .append(CjxMessages.text(" "))
                            .append(CjxMessages.value(location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ())));
                }
            }
            default -> CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                    .append(CjxMessages.value("/money banker <spawn|remove|list>")));
        }
    }

    private void handleShop(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Only players can use chest shop commands."));
            return;
        }
        if (!sender.hasPermission("money.shop")) {
            sendNoPermission(sender);
            return;
        }
        if (args.length < 2) {
            sendShopUsage(sender);
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "create" -> handleShopCreate(player, args);
            case "remove" -> handleShopRemove(player);
            case "info" -> handleShopInfo(player);
            case "list" -> handleShopList(player);
            default -> sendShopUsage(sender);
        }
    }

    private void handleShopCreate(Player player, String[] args) {
        if (args.length < 4) {
            sendShopUsage(player);
            return;
        }
        ShopType type;
        try {
            type = ShopType.valueOf(args[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Shop type must be buy or sell."));
            return;
        }
        BigDecimal price = parsePositiveAmount(player, args[3]);
        if (price == null) {
            return;
        }
        Block block = targetContainerBlock(player);
        if (block == null) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Look at a chest or barrel within 5 blocks."));
            return;
        }
        if (plugin.getChestShopManager().getShop(block.getLocation()) != null) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("That container is already a shop."));
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Hold the item this shop should trade."));
            return;
        }
        ChestShop shop = plugin.getChestShopManager().createShop(player, block, type, price, item);
        CjxMessages.success(player, "Money", CjxMessages.successText("Created ")
                .append(CjxMessages.value(shop.getType().name().toLowerCase(Locale.ROOT)))
                .append(CjxMessages.successText(" shop for "))
                .append(CjxMessages.value(item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')))
                .append(CjxMessages.successText(" at "))
                .append(CjxMessages.value(plugin.getFormatter().format(price)))
                .append(CjxMessages.successText(".")));
    }

    private void handleShopRemove(Player player) {
        Block block = targetContainerBlock(player);
        if (block == null || plugin.getChestShopManager().getShop(block.getLocation()) == null) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Look at a chest shop within 5 blocks."));
            return;
        }
        ChestShop shop = plugin.getChestShopManager().getShop(block.getLocation());
        if (!shop.getOwnerId().equals(player.getUniqueId()) && !plugin.isAdmin(player)) {
            sendNoPermission(player);
            return;
        }
        plugin.getChestShopManager().removeShop(block.getLocation());
        CjxMessages.success(player, "Money", CjxMessages.successText("Chest shop removed."));
    }

    private void handleShopInfo(Player player) {
        Block block = targetContainerBlock(player);
        ChestShop shop = block == null ? null : plugin.getChestShopManager().getShop(block.getLocation());
        if (shop == null) {
            CjxMessages.warning(player, "Money", CjxMessages.warningText("Look at a chest shop within 5 blocks."));
            return;
        }
        CjxMessages.info(player, "Money", CjxMessages.label("Chest Shop")
                .append(CjxMessages.text(": "))
                .append(CjxMessages.value(shop.getType().name().toLowerCase(Locale.ROOT)))
                .append(CjxMessages.text(" "))
                .append(CjxMessages.value(shop.getItem().getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')))
                .append(CjxMessages.text(" for "))
                .append(CjxMessages.value(plugin.getFormatter().format(shop.getPrice())))
                .append(CjxMessages.text(" by "))
                .append(CjxMessages.value(shop.getOwnerName())));
    }

    private void handleShopList(Player player) {
        List<ChestShop> shops = plugin.getChestShopManager().getShopsForOwner(player.getUniqueId());
        if (shops.isEmpty()) {
            CjxMessages.info(player, "Money", CjxMessages.text("You do not own any chest shops."));
            return;
        }
        CjxMessages.info(player, "Money", CjxMessages.label("Your Chest Shops")
                .append(CjxMessages.text(": "))
                .append(CjxMessages.value(String.valueOf(shops.size()))));
        for (ChestShop shop : shops) {
            Location location = shop.getLocation();
            CjxMessages.info(player, "Money", CjxMessages.value(shop.getType().name().toLowerCase(Locale.ROOT))
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.value(shop.getItem().getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')))
                    .append(CjxMessages.text(" "))
                    .append(CjxMessages.value(plugin.getFormatter().format(shop.getPrice())))
                    .append(CjxMessages.text(" at "))
                    .append(CjxMessages.value(location == null || location.getWorld() == null
                            ? "unknown" : location.getWorld().getName() + " " + location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ())));
        }
    }

    private void handleAdmin(CommandSender sender, String[] args) {
        if (!plugin.isAdmin(sender)) {
            sendNoPermission(sender);
            return;
        }
        if (args.length < 3) {
            sendAdminUsage(sender);
            return;
        }

        Optional<ResolvedAccount> target = resolveKnownOrOnline(args[2]);
        if (target.isEmpty()) {
            sendUnknownPlayer(sender, args[2]);
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        boolean bank = action.startsWith("bank");
        String normalizedAction = bank ? action.substring(4) : action;
        String reason = args.length >= 5 ? join(args, 4) : "Admin: " + sender.getName();

        if (normalizedAction.equals("reset")) {
            if (bank) {
                plugin.getStorage().setBankBalance(target.get().playerId(), target.get().name(), BigDecimal.ZERO);
            } else {
                plugin.getStorage().setBalance(target.get().playerId(), target.get().name(), plugin.getInitialBalance());
            }
            plugin.getStorage().addHistory(bank ? "admin-bank-reset" : "admin-reset", null, sender.getName(),
                    target.get().playerId(), target.get().name(), bank ? BigDecimal.ZERO : plugin.getInitialBalance(), reason);
            plugin.saveAfterCommand();
            sendUpdated(sender, target.get());
            return;
        }

        if (args.length < 4) {
            sendAdminUsage(sender);
            return;
        }

        BigDecimal amount = parseNonNegativeAmount(sender, args[3]);
        if (amount == null) {
            return;
        }

        boolean changed;
        switch (normalizedAction) {
            case "set" -> {
                if (bank) {
                    plugin.getStorage().setBankBalance(target.get().playerId(), target.get().name(), amount);
                } else {
                    plugin.getStorage().setBalance(target.get().playerId(), target.get().name(), amount);
                }
                changed = true;
            }
            case "add" -> changed = bank
                    ? plugin.getStorage().depositBank(target.get().playerId(), target.get().name(), amount)
                    : plugin.getStorage().deposit(target.get().playerId(), target.get().name(), amount);
            case "remove" -> changed = bank
                    ? plugin.getStorage().withdrawBank(target.get().playerId(), target.get().name(), amount)
                    : plugin.getStorage().withdraw(target.get().playerId(), target.get().name(), amount);
            default -> {
                sendAdminUsage(sender);
                return;
            }
        }
        if (!changed) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Admin operation failed."));
            return;
        }
        plugin.getStorage().addHistory("admin-" + action, null, sender.getName(), target.get().playerId(),
                target.get().name(), amount, reason);
        plugin.saveAfterCommand();
        sendUpdated(sender, target.get());
    }

    private boolean requiresConfirmation(Player player, ResolvedAccount target, BigDecimal amount) {
        if (plugin.getConfirmationThreshold().signum() <= 0 || amount.compareTo(plugin.getConfirmationThreshold()) < 0) {
            return false;
        }
        long now = System.currentTimeMillis();
        PendingTransfer pending = pendingTransfers.get(player.getUniqueId());
        if (pending != null && pending.targetId().equals(target.playerId()) && pending.amount().compareTo(amount) == 0
                && pending.expiresAt() > now) {
            return false;
        }
        pendingTransfers.put(player.getUniqueId(),
                new PendingTransfer(target.playerId(), target.name(), amount, now + plugin.getConfirmationSeconds() * 1000L));
        CjxMessages.warning(player, "Money", CjxMessages.warningText("Run the same pay command again within ")
                .append(CjxMessages.value(plugin.getConfirmationSeconds() + "s"))
                .append(CjxMessages.warningText(" to confirm sending "))
                .append(CjxMessages.value(plugin.getFormatter().format(amount)))
                .append(CjxMessages.warningText(" to "))
                .append(CjxMessages.value(target.name()))
                .append(CjxMessages.warningText(".")));
        return true;
    }

    private void sendBalance(CommandSender sender, MoneyAccount account) {
        CjxMessages.info(sender, "Money", CjxMessages.label(account.getPlayerName())
                .append(CjxMessages.text(" wallet: "))
                .append(CjxMessages.value(plugin.getFormatter().format(account.getWalletBalance())))
                .append(CjxMessages.text(" bank: "))
                .append(CjxMessages.value(plugin.getFormatter().format(account.getBankBalance())))
                .append(CjxMessages.text(" total: "))
                .append(CjxMessages.value(plugin.getFormatter().format(account.getWalletBalance().add(account.getBankBalance())))));
        if (account.hasBankAccess(System.currentTimeMillis())) {
            long minutes = Math.max(1L, (account.getBankAccessUntil() - System.currentTimeMillis()) / 60_000L);
            CjxMessages.info(sender, "Money", CjxMessages.text("Bank direct spending active for ")
                    .append(CjxMessages.value(minutes + "m"))
                    .append(CjxMessages.text(".")));
        }
    }

    private void sendUpdated(CommandSender sender, ResolvedAccount target) {
        MoneyAccount account = plugin.getStorage().touchAccount(target.playerId(), target.name());
        CjxMessages.success(sender, "Money", CjxMessages.successText("Updated ")
                .append(CjxMessages.value(target.name()))
                .append(CjxMessages.successText(". Wallet "))
                .append(CjxMessages.value(plugin.getFormatter().format(account.getWalletBalance())))
                .append(CjxMessages.successText(", bank "))
                .append(CjxMessages.value(plugin.getFormatter().format(account.getBankBalance())))
                .append(CjxMessages.successText(".")));
    }

    private BigDecimal parseBankAmount(Player player, String amountText, boolean walletSource) {
        if (amountText.equalsIgnoreCase("all")) {
            return walletSource ? plugin.getStorage().getWalletBalance(player.getUniqueId())
                    : plugin.getStorage().getBankBalance(player.getUniqueId());
        }
        return parsePositiveAmount(player, amountText);
    }

    private BigDecimal parsePositiveAmount(CommandSender sender, String amountText) {
        BigDecimal amount = parseNonNegativeAmount(sender, amountText);
        if (amount == null) {
            return null;
        }
        if (amount.signum() <= 0) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Amount must be greater than zero."));
            return null;
        }
        return amount;
    }

    private BigDecimal parseNonNegativeAmount(CommandSender sender, String amountText) {
        try {
            BigDecimal amount = plugin.getFormatter().normalize(new BigDecimal(amountText));
            if (amount.signum() < 0) {
                CjxMessages.warning(sender, "Money", CjxMessages.warningText("Amount cannot be negative."));
                return null;
            }
            return amount;
        } catch (NumberFormatException exception) {
            CjxMessages.warning(sender, "Money", CjxMessages.warningText("Invalid amount: ")
                    .append(CjxMessages.value(amountText))
                    .append(CjxMessages.warningText(".")));
            return null;
        }
    }

    private Optional<ResolvedAccount> resolveKnownOrOnline(String playerName) {
        Player online = Bukkit.getPlayerExact(playerName);
        if (online != null) {
            plugin.getStorage().touchAccount(online.getUniqueId(), online.getName());
            return Optional.of(new ResolvedAccount(online.getUniqueId(), online.getName()));
        }
        return plugin.getStorage().findByName(playerName)
                .map(account -> new ResolvedAccount(account.getPlayerId(), account.getPlayerName()));
    }

    private void sendUnknownPlayer(CommandSender sender, String playerName) {
        CjxMessages.warning(sender, "Money", CjxMessages.warningText("No known money account for ")
                .append(CjxMessages.value(playerName))
                .append(CjxMessages.warningText(". The player must join once first.")));
    }

    private void sendUsage(CommandSender sender) {
        CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                .append(CjxMessages.value("/money"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money balance [player]"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money pay <player> <amount>"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money bank")));
    }

    private void sendShopUsage(CommandSender sender) {
        CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                .append(CjxMessages.value("/money shop create <buy|sell> <price>"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money shop <remove|info|list>")));
    }

    private void sendPayUsage(CommandSender sender) {
        CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                .append(CjxMessages.value("/money pay <player> <amount>")));
    }

    private void sendBankUsage(CommandSender sender) {
        CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                .append(CjxMessages.value("/money bank <deposit|withdraw> <amount|all>"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money bank access"))
                .append(CjxMessages.text(", "))
                .append(CjxMessages.value("/money bank upgrade")));
    }

    private void sendAdminUsage(CommandSender sender) {
        CjxMessages.info(sender, "Money", CjxMessages.text("Usage: ")
                .append(CjxMessages.value("/money admin <set|add|remove|reset|bankset|bankadd|bankremove|bankreset> <player> [amount] [reason]")));
    }

    private void sendNoPermission(CommandSender sender) {
        CjxMessages.warning(sender, "Money", CjxMessages.warningText("You do not have permission to use this command."));
    }

    private List<String> completeKnownAndOnlineNames(String prefix) {
        List<String> names = new ArrayList<>(plugin.getStorage().findKnownNamesStartingWith(prefix));
        for (Player player : Bukkit.getOnlinePlayers()) {
            addIfStartsWith(names, player.getName(), prefix);
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private List<String> completeFixed(String prefix, String... values) {
        List<String> result = new ArrayList<>();
        for (String value : values) {
            addIfStartsWith(result, value, prefix);
        }
        return result;
    }

    private boolean isPayCommand(String value) {
        return value.equalsIgnoreCase("pay")
                || value.equalsIgnoreCase("transfer")
                || value.equalsIgnoreCase("send");
    }

    private void addIfStartsWith(List<String> values, String value, String prefix) {
        if (value.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)) && !values.contains(value)) {
            values.add(value);
        }
    }

    private String join(String[] values, int start) {
        StringBuilder result = new StringBuilder();
        for (int i = start; i < values.length; i++) {
            if (result.length() > 0) {
                result.append(" ");
            }
            result.append(values[i]);
        }
        return result.toString();
    }

    private Block targetContainerBlock(Player player) {
        Block block = player.getTargetBlockExact(5);
        if (block == null || block.getType() == Material.AIR || !(block.getState() instanceof Container)) {
            return null;
        }
        return block;
    }

    private record ResolvedAccount(UUID playerId, String name) {
    }

    private record PendingTransfer(UUID targetId, String targetName, BigDecimal amount, long expiresAt) {
    }
}
