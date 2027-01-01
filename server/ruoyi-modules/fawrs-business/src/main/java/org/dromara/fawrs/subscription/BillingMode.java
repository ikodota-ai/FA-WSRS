package org.dromara.fawrs.subscription;

public enum BillingMode {
    ITEM,
    PERIOD,
    NONE;

    public static BillingMode parse(String value) {
        if (value == null || value.isBlank()) {
            return ITEM;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return ITEM;
        }
    }
}
