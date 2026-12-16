package com.fiep.factoring_sys.dashboard;

import java.math.BigDecimal;

public record DashboardPortfolioSummary(
        BigDecimal totalInvoiceVolume,
        BigDecimal activeFinancedExposure,
        BigDecimal totalFeeEarned,
        BigDecimal totalCollected,
        BigDecimal outstandingReceivableBalance,
        BigDecimal collectionRatePercent,
        BigDecimal totalReserveHeld,
        String topDebtorName,
        BigDecimal topDebtorExposure,
        BigDecimal topDebtorSharePercent,
        AgingBucket current,
        AgingBucket days1To30,
        AgingBucket days31To60,
        AgingBucket days61Plus
) {
    public record AgingBucket(long count, BigDecimal amount) {
    }
}
