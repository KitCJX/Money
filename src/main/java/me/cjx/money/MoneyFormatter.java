package me.cjx.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class MoneyFormatter {
    private final String symbol;
    private final boolean symbolBefore;
    private final int decimalPlaces;
    private final DecimalFormat decimalFormat;

    public MoneyFormatter(MoneyPlugin plugin) {
        this.symbol = plugin.getConfig().getString("currency-symbol", "$");
        this.symbolBefore = plugin.getConfig().getBoolean("currency-symbol-before", true);
        this.decimalPlaces = Math.max(0, plugin.getConfig().getInt("decimal-places", 2));

        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.US);
        this.decimalFormat = new DecimalFormat(createPattern(decimalPlaces), symbols);
        this.decimalFormat.setRoundingMode(RoundingMode.HALF_UP);
    }

    public int getDecimalPlaces() {
        return decimalPlaces;
    }

    public BigDecimal normalize(BigDecimal amount) {
        return amount.setScale(decimalPlaces, RoundingMode.HALF_UP);
    }

    public String format(BigDecimal amount) {
        String formatted = decimalFormat.format(normalize(amount));
        if (symbol.isBlank()) {
            return formatted;
        }
        return symbolBefore ? symbol + formatted : formatted + " " + symbol;
    }

    private String createPattern(int decimalPlaces) {
        StringBuilder pattern = new StringBuilder("#,##0");
        if (decimalPlaces > 0) {
            pattern.append(".");
            pattern.append("0".repeat(decimalPlaces));
        }
        return pattern.toString();
    }
}
