package me.cjx.money;

import java.math.BigDecimal;
import java.util.UUID;

public record MoneyTransaction(long createdAt, String type, UUID fromId, String fromName, UUID toId, String toName,
                               BigDecimal amount, String reason) {
}
