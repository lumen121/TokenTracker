package com.tokentracker.app;

import java.util.Locale;

public final class TokenFormatter {
    private TokenFormatter() {
    }

    public static String tokens(long value) {
        long absolute = Math.abs(value);
        if (absolute >= 1_000_000_000L) {
            return String.format(Locale.US, "%.2fB", value / 1_000_000_000.0);
        }
        if (absolute >= 1_000_000L) {
            return String.format(Locale.US, "%.2fM", value / 1_000_000.0);
        }
        if (absolute >= 1_000L) {
            return String.format(Locale.US, "%.1fK", value / 1_000.0);
        }
        return String.format(Locale.US, "%d", value);
    }

    public static String fullTokens(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    public static String usd(double value) {
        if (Math.abs(value) < 0.01) {
            return String.format(Locale.US, "$%.4f", value);
        }
        return String.format(Locale.US, "$%.2f", value);
    }

    public static int progress(double used, double limit) {
        if (limit <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(100, (int) Math.round((used / limit) * 100.0)));
    }

    public static String limitText(long used, long limit) {
        if (limit <= 0) {
            return fullTokens(used) + " / 未设置";
        }
        return fullTokens(used) + " / " + fullTokens(limit);
    }

    public static String budgetText(double used, double budget) {
        if (budget <= 0) {
            return usd(used) + " / 未设置";
        }
        return usd(used) + " / " + usd(budget);
    }
}
