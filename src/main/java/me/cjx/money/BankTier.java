package me.cjx.money;

import java.math.BigDecimal;

public record BankTier(String id, String name, BigDecimal upgradeCost, BigDecimal bankLimit, BigDecimal interestCap) {
}
