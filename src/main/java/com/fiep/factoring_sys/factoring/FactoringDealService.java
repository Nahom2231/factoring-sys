package com.fiep.factoring_sys.factoring;

import com.fiep.factoring_sys.audit.AuditLogService;
import com.fiep.factoring_sys.company.Company;
import com.fiep.factoring_sys.credit.CreditAssessment;
import com.fiep.factoring_sys.credit.CreditAssessmentRepository;
import com.fiep.factoring_sys.credit.CreditDecision;
import com.fiep.factoring_sys.exception.ResourceNotFoundException;
import com.fiep.factoring_sys.invoice.Invoice;
import com.fiep.factoring_sys.invoice.InvoiceRepository;
import com.fiep.factoring_sys.invoice.InvoiceVerificationStatus;
import com.fiep.factoring_sys.payment.PaymentRepository;
import com.fiep.factoring_sys.pricing.PricingRule;
import com.fiep.factoring_sys.pricing.PricingRuleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FactoringDealService {

    private final FactoringDealRepository repository;
    private final InvoiceRepository invoiceRepository;
    private final PricingRuleRepository pricingRuleRepository;

    @Autowired(required = false)
    private PaymentRepository paymentRepository;

    @Autowired(required = false)
    private CreditAssessmentRepository creditAssessmentRepository;

    @Autowired(required = false)
    private AuditLogService auditLogService;

    public FactoringDealService(
            FactoringDealRepository repository,
            InvoiceRepository invoiceRepository) {
        this(repository, invoiceRepository, null);
    }

    public FactoringDealService(
            FactoringDealRepository repository,
            InvoiceRepository invoiceRepository,
            PricingRuleRepository pricingRuleRepository) {
        this(repository, invoiceRepository, pricingRuleRepository, null);
    }

    @Autowired
    public FactoringDealService(
            FactoringDealRepository repository,
            InvoiceRepository invoiceRepository,
            @Autowired(required = false) PricingRuleRepository pricingRuleRepository,
            @Autowired(required = false) CreditAssessmentRepository creditAssessmentRepository) {

        this.repository = repository;
        this.invoiceRepository = invoiceRepository;
        this.pricingRuleRepository = pricingRuleRepository;
        this.creditAssessmentRepository = creditAssessmentRepository;
    }

    public FactoringDeal createDeal(FactoringDeal deal) {
        if (deal.getStatus() == null) {
            deal.setStatus(FactoringStatus.PENDING);
        }

        calculateAmounts(deal);
        enforceUnderwritingGuardrails(deal, deal.getInvoice(), null);
        FactoringDeal saved = repository.save(deal);
        FactoringStatus statusForAudit = saved != null ? saved.getStatus() : deal.getStatus();
        logAudit("CREATE DEAL (" + statusForAudit + ")");
        return saved;
    }

    public List<FactoringDeal> getAllDeals() {
        return repository.findAll();
    }

    public FactoringDeal updateDeal(UUID id, FactoringDeal updatedDeal) {
        FactoringDeal existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Deal not found"));

        existing.setStatus(updatedDeal.getStatus());
        existing.setInvoice(updatedDeal.getInvoice());
        existing.setPricingRule(updatedDeal.getPricingRule());
        existing.setPricingRuleName(updatedDeal.getPricingRuleName());
        existing.setAdvanceRatePercent(updatedDeal.getAdvanceRatePercent());
        existing.setFeeRatePercent(updatedDeal.getFeeRatePercent());
        calculateAmounts(existing);
        enforceUnderwritingGuardrails(existing, existing.getInvoice(), id);

        FactoringDeal saved = repository.save(existing);
        FactoringStatus statusForAudit = saved != null ? saved.getStatus() : existing.getStatus();
        logAudit("UPDATE DEAL (" + statusForAudit + ")");
        return saved;
    }

    @Transactional
    public void deleteDeal(UUID id) {
        if (id == null) {
            return;
        }
        if (paymentRepository != null) {
            paymentRepository.deleteByFactoringDealId(id);
        }
        repository.deleteByDealId(id);
        logAudit("DELETE DEAL");
    }

    private void calculateAmounts(FactoringDeal deal) {
        if (deal.getInvoice() == null || deal.getInvoice().getId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "An invoice is required for a factoring deal.");
        }
        Invoice invoice = invoiceRepository.findById(deal.getInvoice().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice not found"));

        // If pricing rule is attached by ID, resolve it
        PricingRule resolvedRule = null;
        if (deal.getPricingRule() != null && deal.getPricingRule().getId() != null && pricingRuleRepository != null) {
            resolvedRule = pricingRuleRepository.findById(deal.getPricingRule().getId()).orElse(null);
            if (resolvedRule != null) {
                deal.setPricingRule(resolvedRule);
                deal.setPricingRuleName(resolvedRule.getName());
            }
        }

        // If advance/fee rate are missing, fall back to resolved rule or default rule
        if ((deal.getAdvanceRatePercent() == null || deal.getFeeRatePercent() == null) && pricingRuleRepository != null) {
            if (resolvedRule == null) {
                resolvedRule = pricingRuleRepository.findByIsDefaultTrue().orElse(null);
            }
            if (resolvedRule != null) {
                deal.setPricingRule(resolvedRule);
                deal.setPricingRuleName(resolvedRule.getName());
                if (deal.getAdvanceRatePercent() == null) {
                    deal.setAdvanceRatePercent(resolvedRule.getAdvanceRatePercent());
                }
                if (deal.getFeeRatePercent() == null) {
                    deal.setFeeRatePercent(resolvedRule.getFeeRatePercent());
                }
            }
        }

        BigDecimal advanceRate = deal.getAdvanceRatePercent();
        BigDecimal feeRate = deal.getFeeRatePercent();

        if (advanceRate == null || feeRate == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Advance rate and fee rate are required.");
        }
        if (advanceRate.signum() <= 0 || advanceRate.compareTo(new BigDecimal("100")) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Advance rate must be greater than 0 and no more than 100 percent.");
        }
        if (feeRate.signum() <= 0 || feeRate.compareTo(advanceRate) >= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Fee rate must be greater than 0 and lower than the advance rate.");
        }

        BigDecimal invoiceAmount = invoice.getAmount();
        if (invoiceAmount == null || invoiceAmount.signum() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "The selected invoice must have a positive amount.");
        }
        BigDecimal financedAmount = percentageOf(invoiceAmount, advanceRate);
        BigDecimal fee = percentageOf(invoiceAmount, feeRate);
        if (financedAmount.signum() <= 0
                || fee.signum() <= 0
                || financedAmount.compareTo(fee) <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "The rates must produce a positive financed amount, fee, and net disbursement.");
        }

        deal.setInvoice(invoice);
        deal.setInvoiceAmount(invoiceAmount);
        deal.setFinancedAmount(financedAmount);
        deal.setFee(fee);

        if (deal.getPricingRuleName() == null || deal.getPricingRuleName().isBlank()) {
            deal.setPricingRuleName(resolvedRule != null ? resolvedRule.getName() : "Custom");
        }
    }

    private void enforceUnderwritingGuardrails(FactoringDeal deal, Invoice invoice, UUID excludedDealId) {
        if (invoice.getId() != null) {
            boolean duplicate = excludedDealId == null
                    ? repository.existsByInvoiceId(invoice.getId())
                    : repository.existsByInvoiceIdAndIdNot(invoice.getId(), excludedDealId);
            if (duplicate) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "A factoring deal already exists for this invoice.");
            }
        }

        FactoringStatus targetStatus = deal.getStatus();
        if (targetStatus != FactoringStatus.APPROVED && targetStatus != FactoringStatus.DISBURSED) {
            return;
        }

        if (invoice.getVerificationStatus() == InvoiceVerificationStatus.REJECTED) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Rejected invoices cannot be approved or disbursed.");
        }

        Map<UUID, Company> linkedCompanies = new LinkedHashMap<>();
        addLinkedCompany(linkedCompanies, invoice.getCarrier());
        addLinkedCompany(linkedCompanies, invoice.getShipper());
        addLinkedCompany(linkedCompanies, invoice.getCompany());

        for (Company company : linkedCompanies.values()) {
            if (creditAssessmentRepository != null) {
                List<CreditAssessment> assessments = creditAssessmentRepository.findByCompanyId(company.getId());
                if (assessments != null && !assessments.isEmpty()) {
                    CreditAssessment latest = assessments.get(assessments.size() - 1);
                    if (latest.getDecision() == CreditDecision.NO_BUY) {
                        String label = company.getCompanyName() != null ? company.getCompanyName() : "this company";
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Cannot approve or disburse: credit assessment for " + label + " is NO_BUY.");
                    }
                }
            }

            BigDecimal creditLimit = company.getCreditLimit();
            if (creditLimit != null && creditLimit.signum() > 0 && deal.getFinancedAmount() != null) {
                BigDecimal openExposure = repository.sumOpenExposureByCompany(company.getId(), excludedDealId);
                if (openExposure == null) {
                    openExposure = BigDecimal.ZERO;
                }
                BigDecimal projected = openExposure.add(deal.getFinancedAmount());
                if (projected.compareTo(creditLimit) > 0) {
                    BigDecimal remaining = creditLimit.subtract(openExposure).max(BigDecimal.ZERO);
                    String label = company.getCompanyName() != null ? company.getCompanyName() : "company";
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Financed amount exceeds credit limit for " + label
                                    + ". Remaining limit: " + remaining.toPlainString());
                }
            }
        }
    }

    private void addLinkedCompany(Map<UUID, Company> map, Company company) {
        if (company != null && company.getId() != null) {
            map.putIfAbsent(company.getId(), company);
        }
    }

    private void logAudit(String action) {
        if (auditLogService != null) {
            auditLogService.log(auditLogService.getCurrentUser(), action);
        }
    }

    private BigDecimal percentageOf(BigDecimal amount, BigDecimal percentage) {
        return amount.multiply(percentage)
                .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
    }
}
