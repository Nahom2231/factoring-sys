package com.fiep.factoring_sys.credit;

public enum CreditDecision {
    PURCHASE_INVOICE,
    DO_NOT_PURCHASE_INVOICE,
    BUY,
    NO_BUY;

    public boolean isDeclined() {
        return this == DO_NOT_PURCHASE_INVOICE || this == NO_BUY;
    }

    public boolean isApprovedForPurchase() {
        return this == PURCHASE_INVOICE || this == BUY;
    }
}
