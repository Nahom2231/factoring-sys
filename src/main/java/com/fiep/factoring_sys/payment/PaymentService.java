package com.fiep.factoring_sys.payment;

import com.fiep.factoring_sys.audit.AuditLogService;
import com.fiep.factoring_sys.company.Company;
import com.fiep.factoring_sys.exception.ResourceNotFoundException;
import com.fiep.factoring_sys.factoring.FactoringDeal;
import com.fiep.factoring_sys.factoring.FactoringDealRepository;
import com.fiep.factoring_sys.factoring.FactoringStatus;
import com.fiep.factoring_sys.invoice.Invoice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository repository;
    private final FactoringDealRepository factoringDealRepository;
    private final AuditLogService auditLogService;

    public PaymentService(
            PaymentRepository repository,
            FactoringDealRepository factoringDealRepository,
            AuditLogService auditLogService) {

        this.repository = repository;
        this.factoringDealRepository = factoringDealRepository;
        this.auditLogService = auditLogService;
    }

    public Payment createPayment(Payment payment) {
        if (payment.getStatus() == null) {
            payment.setStatus(PaymentStatus.PENDING);
        }

        FactoringDeal deal = loadDeal(payment.getFactoringDeal());
        payment.setFactoringDeal(deal);
        normalizeStatusAndDate(payment);

        BigDecimal totalReceived = validateReceivedTotal(payment, null);
        Payment saved = repository.save(payment);
        autoCloseDealIfSettled(deal, totalReceived);
        return saved;
    }

    public List<Payment> getAllPayments() {
        return repository.findAll();
    }

    public List<PaymentCollectionItem> getCollections() {
        return repository.findAll().stream()
                .map(this::toCollectionItem)
                .sorted(Comparator.comparing(
                        PaymentCollectionItem::expectedDate,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    public long sweepOverduePayments() {
        LocalDate today = LocalDate.now();
        List<Payment> existingPayments = repository.findAll();
        List<Payment> overdueToSave = new ArrayList<>();

        Set<UUID> dealsWithOpenCollections = new HashSet<>();
        Map<UUID, BigDecimal> receivedByDeal = new HashMap<>();

        for (Payment payment : existingPayments) {
            FactoringDeal deal = payment.getFactoringDeal();
            UUID dealId = deal == null ? null : deal.getId();
            if (dealId != null) {
                if (payment.getStatus() == PaymentStatus.RECEIVED && payment.getAmount() != null) {
                    receivedByDeal.merge(dealId, payment.getAmount(), BigDecimal::add);
                } else if (payment.getStatus() == PaymentStatus.PENDING
                        || payment.getStatus() == PaymentStatus.OVERDUE) {
                    dealsWithOpenCollections.add(dealId);
                }
            }

            if (payment.getStatus() == PaymentStatus.PENDING) {
                LocalDate expectedDate = getExpectedDate(payment);
                if (expectedDate != null && expectedDate.isBefore(today)) {
                    payment.setStatus(PaymentStatus.OVERDUE);
                    payment.setPaymentDate(null);
                    overdueToSave.add(payment);
                }
            }
        }

        List<FactoringDeal> deals = factoringDealRepository.findAll();
        if (deals != null) {
            for (FactoringDeal deal : deals) {
                if (deal == null || deal.getId() == null) {
                    continue;
                }
                FactoringStatus dealStatus = deal.getStatus();
                if (dealStatus != FactoringStatus.APPROVED && dealStatus != FactoringStatus.DISBURSED) {
                    continue;
                }
                Invoice invoice = deal.getInvoice();
                LocalDate dueDate = invoice == null ? null : invoice.getDueDate();
                if (dueDate == null || !dueDate.isBefore(today)) {
                    continue;
                }
                if (dealsWithOpenCollections.contains(deal.getId())) {
                    continue;
                }

                BigDecimal financed = deal.getFinancedAmount();
                if (financed == null || financed.signum() <= 0) {
                    continue;
                }
                BigDecimal alreadyReceived = receivedByDeal.getOrDefault(deal.getId(), BigDecimal.ZERO);
                BigDecimal remaining = financed.subtract(alreadyReceived);
                if (remaining.signum() > 0) {
                    Payment generated = new Payment();
                    generated.setFactoringDeal(deal);
                    generated.setAmount(remaining);
                    generated.setStatus(PaymentStatus.OVERDUE);
                    overdueToSave.add(generated);
                }
            }
        }

        if (overdueToSave.isEmpty()) {
            return 0;
        }

        repository.saveAll(overdueToSave);
        auditLogService.log(
                auditLogService.getCurrentUser(),
                "SWEPT " + overdueToSave.size() + " OVERDUE PAYMENTS");
        return overdueToSave.size();
    }

    public Payment getPaymentById(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
    }

    public Payment updatePayment(UUID id, Payment updatedPayment) {
        Payment existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));

        existing.setAmount(updatedPayment.getAmount());
        existing.setPaymentDate(updatedPayment.getPaymentDate());
        existing.setStatus(updatedPayment.getStatus() != null
                ? updatedPayment.getStatus()
                : PaymentStatus.PENDING);

        FactoringDeal deal = loadDeal(updatedPayment.getFactoringDeal());
        existing.setFactoringDeal(deal);
        normalizeStatusAndDate(existing);

        BigDecimal totalReceived = validateReceivedTotal(existing, id);
        Payment saved = repository.save(existing);
        autoCloseDealIfSettled(deal, totalReceived);
        return saved;
    }

    public void deletePayment(UUID id) {
        Payment payment = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        repository.delete(payment);
    }

    public Payment save(Payment payment) {
        return repository.save(payment);
    }

    private PaymentCollectionItem toCollectionItem(Payment payment) {
        FactoringDeal deal = payment.getFactoringDeal();
        Invoice invoice = deal == null ? null : deal.getInvoice();
        Company company = invoice == null ? null : invoice.getCompany();
        String carrierDisplay = resolveCarrierDisplay(company, invoice);
        String shipperDisplay = resolveShipperDisplay(invoice);
        LocalDate expectedDate = invoice == null ? null : invoice.getDueDate();
        LocalDate receivedDate = payment.getPaymentDate();
        BigDecimal receivedForDeal = deal == null
                ? BigDecimal.ZERO
                : repository.sumAmountByDealAndStatus(
                        deal.getId(),
                        PaymentStatus.RECEIVED,
                        null);
        if (receivedForDeal == null) {
            receivedForDeal = BigDecimal.ZERO;
        }
        BigDecimal financedAmount = deal == null || deal.getFinancedAmount() == null
                ? BigDecimal.ZERO
                : deal.getFinancedAmount();
        BigDecimal remainingBalance = financedAmount.subtract(receivedForDeal)
                .max(BigDecimal.ZERO);

        long daysLate = 0;
        if (expectedDate != null) {
            if (payment.getStatus() == PaymentStatus.RECEIVED) {
                if (receivedDate != null) {
                    daysLate = Math.max(0, ChronoUnit.DAYS.between(expectedDate, receivedDate));
                }
            } else {
                daysLate = Math.max(0, ChronoUnit.DAYS.between(expectedDate, LocalDate.now()));
            }
        }

        return new PaymentCollectionItem(
                payment.getId(),
                deal == null ? null : deal.getId(),
                invoice == null ? null : invoice.getInvoiceNumber(),
                carrierDisplay,
                shipperDisplay,
                payment.getAmount(),
                receivedForDeal,
                financedAmount,
                remainingBalance,
                expectedDate,
                receivedDate,
                daysLate,
                payment.getStatus(),
                payment.getReceiptPath() != null && !payment.getReceiptPath().isBlank());
    }

    private void normalizeStatusAndDate(Payment payment) {
        if (payment.getStatus() == PaymentStatus.RECEIVED) {
            if (payment.getPaymentDate() == null) {
                payment.setPaymentDate(LocalDate.now());
            }
            return;
        }

        payment.setPaymentDate(null);
        if (payment.getStatus() == PaymentStatus.PENDING) {
            LocalDate expectedDate = getExpectedDate(payment);
            if (expectedDate != null && expectedDate.isBefore(LocalDate.now())) {
                payment.setStatus(PaymentStatus.OVERDUE);
            }
        }
    }

    private String resolveCarrierDisplay(Company company, Invoice invoice) {
        if (company != null) {
            if (company.getTradeName() != null && !company.getTradeName().isBlank()) {
                return company.getTradeName();
            }
            if (company.getCompanyName() != null && !company.getCompanyName().isBlank()) {
                return company.getCompanyName();
            }
        }
        return invoice != null ? invoice.getCarrierName() : null;
    }

    private String resolveShipperDisplay(Invoice invoice) {
        if (invoice == null) {
            return null;
        }
        if (invoice.getShipperName() != null && !invoice.getShipperName().isBlank()) {
            return invoice.getShipperName();
        }
        return invoice.getBuyerName();
    }

    private LocalDate getExpectedDate(Payment payment) {
        FactoringDeal deal = payment.getFactoringDeal();
        Invoice invoice = deal == null ? null : deal.getInvoice();
        return invoice == null ? null : invoice.getDueDate();
    }

    private BigDecimal validateReceivedTotal(Payment payment, UUID excludedPaymentId) {
        if (payment.getStatus() != PaymentStatus.RECEIVED) {
            return null;
        }
        FactoringDeal deal = payment.getFactoringDeal();
        if (deal == null || deal.getId() == null || deal.getFinancedAmount() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A factoring deal with a financed amount is required.");
        }

        BigDecimal alreadyReceived = repository.sumAmountByDealAndStatus(
                deal.getId(),
                PaymentStatus.RECEIVED,
                excludedPaymentId);
        if (alreadyReceived == null) {
            alreadyReceived = BigDecimal.ZERO;
        }
        if (payment.getAmount() == null) {
            return alreadyReceived;
        }
        BigDecimal proposedTotal = alreadyReceived.add(payment.getAmount());
        if (proposedTotal.compareTo(deal.getFinancedAmount()) > 0) {
            BigDecimal remaining = deal.getFinancedAmount().subtract(alreadyReceived)
                    .max(BigDecimal.ZERO);
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Received payments cannot exceed the financed amount. Remaining balance: "
                            + remaining.toPlainString());
        }
        return proposedTotal;
    }

    private void autoCloseDealIfSettled(FactoringDeal deal, BigDecimal totalReceived) {
        if (deal == null
                || totalReceived == null
                || deal.getFinancedAmount() == null
                || deal.getStatus() == FactoringStatus.CLOSED) {
            return;
        }
        if (totalReceived.compareTo(deal.getFinancedAmount()) >= 0) {
            deal.setStatus(FactoringStatus.CLOSED);
            factoringDealRepository.save(deal);
            String invoiceLabel = deal.getInvoice() != null && deal.getInvoice().getInvoiceNumber() != null
                    ? ": " + deal.getInvoice().getInvoiceNumber()
                    : "";
            if (auditLogService != null) {
                auditLogService.log(
                        auditLogService.getCurrentUser(),
                        "AUTO-CLOSE DEAL" + invoiceLabel);
            }
        }
    }

    private FactoringDeal loadDeal(FactoringDeal requestedDeal) {
        if (requestedDeal == null || requestedDeal.getId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A factoring deal is required.");
        }
        return factoringDealRepository.findById(requestedDeal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Factoring deal not found"));
    }
}
