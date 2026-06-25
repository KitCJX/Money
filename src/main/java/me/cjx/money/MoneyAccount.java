package me.cjx.money;

import java.math.BigDecimal;
import java.util.UUID;

public final class MoneyAccount {
    private final UUID playerId;
    private String playerName;
    private BigDecimal walletBalance;
    private BigDecimal bankBalance;
    private long bankAccessUntil;
    private int bankTier;

    public MoneyAccount(UUID playerId, String playerName, BigDecimal walletBalance, BigDecimal bankBalance,
                        long bankAccessUntil) {
        this(playerId, playerName, walletBalance, bankBalance, bankAccessUntil, 0);
    }

    public MoneyAccount(UUID playerId, String playerName, BigDecimal walletBalance, BigDecimal bankBalance,
                        long bankAccessUntil, int bankTier) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.walletBalance = walletBalance;
        this.bankBalance = bankBalance;
        this.bankAccessUntil = bankAccessUntil;
        this.bankTier = bankTier;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getPlayerName() {
        return playerName;
    }

    public void setPlayerName(String playerName) {
        this.playerName = playerName;
    }

    public BigDecimal getBalance() {
        return walletBalance;
    }

    public void setBalance(BigDecimal balance) {
        this.walletBalance = balance;
    }

    public BigDecimal getWalletBalance() {
        return walletBalance;
    }

    public void setWalletBalance(BigDecimal walletBalance) {
        this.walletBalance = walletBalance;
    }

    public BigDecimal getBankBalance() {
        return bankBalance;
    }

    public void setBankBalance(BigDecimal bankBalance) {
        this.bankBalance = bankBalance;
    }

    public long getBankAccessUntil() {
        return bankAccessUntil;
    }

    public void setBankAccessUntil(long bankAccessUntil) {
        this.bankAccessUntil = bankAccessUntil;
    }

    public boolean hasBankAccess(long now) {
        return bankAccessUntil > now;
    }

    public int getBankTier() {
        return bankTier;
    }

    public void setBankTier(int bankTier) {
        this.bankTier = bankTier;
    }
}
