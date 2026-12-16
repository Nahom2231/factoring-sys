package com.fiep.factoring_sys.dashboard;

import com.fiep.factoring_sys.company.CompanyRepository;
import com.fiep.factoring_sys.credit.CreditAssessmentRepository;
import com.fiep.factoring_sys.dashboard.DashboardPortfolioSummary.AgingBucket;
import com.fiep.factoring_sys.factoring.FactoringDeal;
import com.fiep.factoring_sys.factoring.FactoringDealRepository;
import com.fiep.factoring_sys.factoring.FactoringStatus;
import com.fiep.factoring_sys.factoring.ReserveStatus;
import com.fiep.factoring_sys.invoice.Invoice;
import com.fiep.factoring_sys.invoice.InvoiceRepository;
import com.fiep.factoring_sys.invoice.InvoiceVerificationStatus;
import com.fiep.factoring_sys.payment.PaymentCollectionItem;
import com.fiep.factoring_sys.payment.PaymentRepository;
import com.fiep.factoring_sys.payment.PaymentService;
import com.fiep.factoring_sys.payment.PaymentStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardStatisticsController {

    private final CompanyRepository companyRepository;
    private final CreditAssessmentRepository creditAssessmentRepository;
    private final FactoringDealRepository factoringDealRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;

    public DashboardStatisticsController(
            CompanyRepository companyRepository,
            CreditAssessmentRepository creditAssessmentRepository,
            FactoringDealRepository factoringDealRepository,
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            PaymentService paymentService) {
        this.companyRepository = companyRepository;
        this.creditAssessmentRepository = creditAssessmentRepository;
        this.factoringDealRepository = factoringDealRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.paymentService = paymentService;
    }

    @GetMapping("/statistics")
    public Map<String, Long> getStatistics(
            Authentication authentication) {
        Set<String> roles = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .collect(Collectors.toSet());
        Map<String, Long> statistics = new LinkedHashMap<>();

        statistics.put("invoices", invoiceRepository.count());

        if (roles.contains("ROLE_ADMIN")) {
            statistics.put("companies", companyRepository.count());
        }

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_CREDIT_ANALYST")) {
            statistics.put("creditAssessments", creditAssessmentRepository.count());
        }

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_FACTORING_OFFICER")
                || roles.contains("ROLE_FINANCE_OFFICER")) {
            statistics.put("factoringDeals", factoringDealRepository.count());
        }

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_FINANCE_OFFICER")) {
            statistics.put("payments", paymentRepository.count());
        }

        return statistics;
    }

    @GetMapping("/attention")
    public List<DashboardAttentionItem> getAttentionItems(
            Authentication authentication) {
        Set<String> roles = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .collect(Collectors.toSet());
        List<DashboardAttentionItem> items = new ArrayList<>();

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_CREDIT_ANALYST")) {
            addIfPresent(
                    items,
                    "invoices-needing-review",
                    invoiceRepository.countByVerificationStatusIn(List.of(
                            InvoiceVerificationStatus.NOT_CHECKED,
                            InvoiceVerificationStatus.REJECTED)),
                    "/invoices");
        }

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_FACTORING_OFFICER")) {
            addIfPresent(
                    items,
                    "pending-factoring-deals",
                    factoringDealRepository.countByStatus(FactoringStatus.PENDING),
                    "/factoring");
        }

        if (roles.contains("ROLE_ADMIN")
                || roles.contains("ROLE_FINANCE_OFFICER")) {
            addIfPresent(
                    items,
                    "overdue-payments",
                    paymentRepository.countByStatus(PaymentStatus.OVERDUE),
                    "/payments");
        }

        return items;
    }

    @GetMapping("/portfolio")
    public DashboardPortfolioSummary getPortfolioSummary() {
        BigDecimal totalInvoiceVolume = invoiceRepository.findAll().stream()
                .map(Invoice::getAmount)
                .filter(a -> a != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<FactoringDeal> deals = factoringDealRepository.findAll();
        BigDecimal totalFinanced = BigDecimal.ZERO;
        BigDecimal activeFinancedExposure = BigDecimal.ZERO;
        BigDecimal totalFeeEarned = BigDecimal.ZERO;
        BigDecimal totalReserveHeld = BigDecimal.ZERO;
        Map<String, BigDecimal> exposureByDebtor = new LinkedHashMap<>();

        for (FactoringDeal deal : deals) {
            BigDecimal financed = deal.getFinancedAmount() != null ? deal.getFinancedAmount() : BigDecimal.ZERO;
            BigDecimal fee = deal.getFee() != null ? deal.getFee() : BigDecimal.ZERO;
            totalFinanced = totalFinanced.add(financed);
            if (deal.getStatus() != FactoringStatus.CLOSED) {
                activeFinancedExposure = activeFinancedExposure.add(financed);
                Invoice invoice = deal.getInvoice();
                String debtor = invoice != null
                        ? (invoice.getShipperName() != null && !invoice.getShipperName().isBlank()
                                ? invoice.getShipperName().trim()
                                : (invoice.getBuyerName() != null ? invoice.getBuyerName().trim() : ""))
                        : "";
                if (!debtor.isEmpty()) {
                    exposureByDebtor.merge(debtor, financed, BigDecimal::add);
                }
            }
            if (deal.getStatus() != FactoringStatus.PENDING) {
                totalFeeEarned = totalFeeEarned.add(fee);
            }
            if (deal.getReserveStatus() == ReserveStatus.HELD && deal.getReserveAmount() != null) {
                totalReserveHeld = totalReserveHeld.add(deal.getReserveAmount());
            }
        }

        String topDebtorName = null;
        BigDecimal topDebtorExposure = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> entry : exposureByDebtor.entrySet()) {
            if (entry.getValue().compareTo(topDebtorExposure) > 0) {
                topDebtorExposure = entry.getValue();
                topDebtorName = entry.getKey();
            }
        }
        BigDecimal topDebtorSharePercent = activeFinancedExposure.signum() > 0 && topDebtorExposure.signum() > 0
                ? topDebtorExposure.multiply(new BigDecimal("100"))
                        .divide(activeFinancedExposure, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        List<PaymentCollectionItem> collections = paymentService.getCollections();
        BigDecimal totalCollected = BigDecimal.ZERO;

        long currentCount = 0;
        BigDecimal currentAmt = BigDecimal.ZERO;
        long d1To30Count = 0;
        BigDecimal d1To30Amt = BigDecimal.ZERO;
        long d31To60Count = 0;
        BigDecimal d31To60Amt = BigDecimal.ZERO;
        long d61PlusCount = 0;
        BigDecimal d61PlusAmt = BigDecimal.ZERO;

        for (PaymentCollectionItem item : collections) {
            BigDecimal amt = item.amount() != null ? item.amount() : BigDecimal.ZERO;
            if (item.status() == PaymentStatus.RECEIVED) {
                totalCollected = totalCollected.add(amt);
                continue;
            }
            long daysLate = item.daysLate();
            if (daysLate <= 0) {
                currentCount++;
                currentAmt = currentAmt.add(amt);
            } else if (daysLate <= 30) {
                d1To30Count++;
                d1To30Amt = d1To30Amt.add(amt);
            } else if (daysLate <= 60) {
                d31To60Count++;
                d31To60Amt = d31To60Amt.add(amt);
            } else {
                d61PlusCount++;
                d61PlusAmt = d61PlusAmt.add(amt);
            }
        }

        BigDecimal outstandingReceivableBalance = totalFinanced.subtract(totalCollected).max(BigDecimal.ZERO);
        BigDecimal collectionRatePercent = totalFinanced.signum() > 0
                ? totalCollected.multiply(new BigDecimal("100"))
                        .divide(totalFinanced, 1, RoundingMode.HALF_UP)
                        .min(new BigDecimal("100.0"))
                : BigDecimal.ZERO;

        return new DashboardPortfolioSummary(
                totalInvoiceVolume,
                activeFinancedExposure,
                totalFeeEarned,
                totalCollected,
                outstandingReceivableBalance,
                collectionRatePercent,
                totalReserveHeld,
                topDebtorName,
                topDebtorExposure,
                topDebtorSharePercent,
                new AgingBucket(currentCount, currentAmt),
                new AgingBucket(d1To30Count, d1To30Amt),
                new AgingBucket(d31To60Count, d31To60Amt),
                new AgingBucket(d61PlusCount, d61PlusAmt));
    }

    private void addIfPresent(
            List<DashboardAttentionItem> items,
            String key,
            long count,
            String href) {
        if (count > 0) {
            items.add(new DashboardAttentionItem(key, count, href));
        }
    }
}
