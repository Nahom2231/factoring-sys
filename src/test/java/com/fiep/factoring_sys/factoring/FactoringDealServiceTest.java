package com.fiep.factoring_sys.factoring;

import com.fiep.factoring_sys.company.Company;
import com.fiep.factoring_sys.credit.CreditAssessment;
import com.fiep.factoring_sys.credit.CreditAssessmentRepository;
import com.fiep.factoring_sys.credit.CreditDecision;
import com.fiep.factoring_sys.invoice.Invoice;
import com.fiep.factoring_sys.invoice.InvoiceRepository;
import com.fiep.factoring_sys.invoice.InvoiceVerificationStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.fiep.factoring_sys.pricing.PricingRule;
import com.fiep.factoring_sys.pricing.PricingRuleRepository;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class FactoringDealServiceTest {

    @Mock
    private FactoringDealRepository repository;

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private PricingRuleRepository pricingRuleRepository;

    @Mock
    private CreditAssessmentRepository creditAssessmentRepository;

    @InjectMocks
    private FactoringDealService service;

    @Test
    void preservesStatusProvidedWhenCreatingDeal() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        FactoringDeal deal = deal(invoice, "85", "2");
        deal.setStatus(FactoringStatus.APPROVED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(repository.save(deal)).thenReturn(deal);

        FactoringDeal result = service.createDeal(deal);

        assertEquals(FactoringStatus.APPROVED, result.getStatus());
        assertEquals(new BigDecimal("850.00"), result.getFinancedAmount());
        assertEquals(new BigDecimal("20.00"), result.getFee());
    }

    @Test
    void updatesLinkedInvoice() {
        UUID id = UUID.randomUUID();
        FactoringDeal existing = new FactoringDeal();
        FactoringDeal update = new FactoringDeal();
        Invoice invoice = new Invoice();
        invoice.setId(UUID.randomUUID());
        invoice.setAmount(new BigDecimal("1000"));
        invoice.setInvoiceNumber("INV-2001");
        update.setInvoice(invoice);
        update.setAdvanceRatePercent(new BigDecimal("85"));
        update.setFeeRatePercent(new BigDecimal("2"));
        update.setStatus(FactoringStatus.PENDING);
        when(repository.findById(id)).thenReturn(Optional.of(existing));
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(repository.save(existing)).thenReturn(existing);

        FactoringDeal result = service.updateDeal(id, update);

        assertEquals(invoice, result.getInvoice());
        assertEquals(new BigDecimal("850.00"), result.getFinancedAmount());
        assertEquals(new BigDecimal("20.00"), result.getFee());
    }

    @Test
    void calculatesNetDisbursementAndRoundsToTwoDecimals() {
        Invoice invoice = invoice(new BigDecimal("1000.01"));
        FactoringDeal deal = deal(invoice, "82.5", "1.25");
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(repository.save(any(FactoringDeal.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        FactoringDeal result = service.createDeal(deal);

        assertEquals(new BigDecimal("825.01"), result.getFinancedAmount());
        assertEquals(new BigDecimal("12.50"), result.getFee());
        assertEquals(new BigDecimal("812.51"), result.getNetDisbursement());
    }

    @Test
    void rejectsFeeRateEqualToAdvanceRate() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        FactoringDeal deal = deal(invoice, "5", "5");
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));

        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void appliesPricingRuleWhenAttachedWithoutExplicitRates() {
        Invoice invoice = invoice(new BigDecimal("2000.00"));
        UUID ruleId = UUID.randomUUID();
        PricingRule rule = new PricingRule("Standard Freight", new BigDecimal("90.00"), new BigDecimal("3.00"));
        rule.setId(ruleId);

        FactoringDeal deal = new FactoringDeal();
        deal.setInvoice(invoice);
        PricingRule ruleRef = new PricingRule();
        ruleRef.setId(ruleId);
        deal.setPricingRule(ruleRef);

        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(pricingRuleRepository.findById(ruleId)).thenReturn(Optional.of(rule));
        when(repository.save(any(FactoringDeal.class))).thenAnswer(i -> i.getArgument(0));

        FactoringDeal result = service.createDeal(deal);

        assertEquals("Standard Freight", result.getPricingRuleName());
        assertEquals(new BigDecimal("90.00"), result.getAdvanceRatePercent());
        assertEquals(new BigDecimal("3.00"), result.getFeeRatePercent());
        assertEquals(new BigDecimal("1800.00"), result.getFinancedAmount());
        assertEquals(new BigDecimal("60.00"), result.getFee());
        assertEquals(new BigDecimal("1740.00"), result.getNetDisbursement());
    }

    @Test
    void allowsCustomManualRatesToOverridePricingRule() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        UUID ruleId = UUID.randomUUID();
        PricingRule rule = new PricingRule("Standard Freight", new BigDecimal("90.00"), new BigDecimal("3.00"));
        rule.setId(ruleId);

        FactoringDeal deal = new FactoringDeal();
        deal.setInvoice(invoice);
        PricingRule ruleRef = new PricingRule();
        ruleRef.setId(ruleId);
        deal.setPricingRule(ruleRef);
        // User sets custom rates ("make their own")
        deal.setAdvanceRatePercent(new BigDecimal("95.00"));
        deal.setFeeRatePercent(new BigDecimal("1.50"));

        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(pricingRuleRepository.findById(ruleId)).thenReturn(Optional.of(rule));
        when(repository.save(any(FactoringDeal.class))).thenAnswer(i -> i.getArgument(0));

        FactoringDeal result = service.createDeal(deal);

        assertEquals(new BigDecimal("95.00"), result.getAdvanceRatePercent());
        assertEquals(new BigDecimal("1.50"), result.getFeeRatePercent());
        assertEquals(new BigDecimal("950.00"), result.getFinancedAmount());
        assertEquals(new BigDecimal("15.00"), result.getFee());
        assertEquals(new BigDecimal("935.00"), result.getNetDisbursement());
    }

    @Test
    void rejectsApprovalForRejectedInvoice() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setVerificationStatus(InvoiceVerificationStatus.REJECTED);
        FactoringDeal deal = deal(invoice, "85", "3");
        deal.setStatus(FactoringStatus.APPROVED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void rejectsApprovalWhenCompanyHasNoBuyDecision() {
        Company carrier = new Company();
        carrier.setId(UUID.randomUUID());
        carrier.setCompanyName("Risky Transport");
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setCarrier(carrier);

        CreditAssessment assessment = new CreditAssessment();
        assessment.setCompany(carrier);
        assessment.setDecision(CreditDecision.NO_BUY);

        FactoringDeal deal = deal(invoice, "85", "3");
        deal.setStatus(FactoringStatus.APPROVED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(creditAssessmentRepository.findByCompanyId(carrier.getId()))
                .thenReturn(java.util.List.of(assessment));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void rejectsApprovalWhenCompanyCreditLimitExceeded() {
        Company carrier = new Company();
        carrier.setId(UUID.randomUUID());
        carrier.setCompanyName("Capped Carrier");
        carrier.setCreditLimit(new BigDecimal("1000.00"));

        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setCarrier(carrier);

        FactoringDeal deal = deal(invoice, "85", "3");
        deal.setStatus(FactoringStatus.DISBURSED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(creditAssessmentRepository.findByCompanyId(carrier.getId()))
                .thenReturn(java.util.List.of());
        when(repository.sumOpenExposureByCompany(carrier.getId(), null))
                .thenReturn(new BigDecimal("400.00"));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void rejectsApprovalForPastDueInvoice() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setDueDate(LocalDate.now().minusDays(2));

        FactoringDeal deal = deal(invoice, "85", "3");
        deal.setStatus(FactoringStatus.APPROVED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void blocksNonAdminMakerFromApprovingOwnDeal() {
        UUID id = UUID.randomUUID();
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        FactoringDeal existing = deal(invoice, "85", "3");
        existing.setId(id);
        existing.setStatus(FactoringStatus.PENDING);
        existing.setCreatedBy("officer@company.com");

        FactoringDeal update = deal(invoice, "85", "3");
        update.setStatus(FactoringStatus.APPROVED);

        when(repository.findById(id)).thenReturn(Optional.of(existing));
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "officer@company.com",
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_FACTORING_OFFICER"))));
        try {
            assertThrows(ResponseStatusException.class, () -> service.updateDeal(id, update));
            verify(repository, never()).save(any(FactoringDeal.class));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void computesReserveAmountOnDeal() {
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        FactoringDeal deal = deal(invoice, "80", "2");
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(repository.save(any(FactoringDeal.class))).thenAnswer(inv -> inv.getArgument(0));

        FactoringDeal result = service.createDeal(deal);

        assertEquals(new BigDecimal("800.00"), result.getFinancedAmount());
        assertEquals(new BigDecimal("200.00"), result.getReserveAmount());
        assertEquals(ReserveStatus.HELD, result.getReserveStatus());
        assertEquals(RecourseType.RECOURSE, result.getRecourseType());
    }

    @Test
    void rejectsApprovalWhenCompanyHasDoNotPurchaseInvoiceDecision() {
        Company carrier = new Company();
        carrier.setId(UUID.randomUUID());
        carrier.setCompanyName("Declined Carrier");
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setCarrier(carrier);

        CreditAssessment assessment = new CreditAssessment();
        assessment.setCompany(carrier);
        assessment.setDecision(CreditDecision.DO_NOT_PURCHASE_INVOICE);

        FactoringDeal deal = deal(invoice, "85", "3");
        deal.setStatus(FactoringStatus.APPROVED);
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(creditAssessmentRepository.findByCompanyId(carrier.getId()))
                .thenReturn(List.of(assessment));

        assertThrows(ResponseStatusException.class, () -> service.createDeal(deal));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    @Test
    void releasesReserveForClosedDeal() {
        UUID dealId = UUID.randomUUID();
        Invoice invoice = invoice(new BigDecimal("1000.00"));
        invoice.setInvoiceNumber("INV-501");
        FactoringDeal deal = deal(invoice, "80", "2");
        deal.setId(dealId);
        deal.setInvoiceAmount(new BigDecimal("1000.00"));
        deal.setFinancedAmount(new BigDecimal("800.00"));
        deal.setStatus(FactoringStatus.CLOSED);
        deal.setReserveStatus(ReserveStatus.HELD);

        when(repository.findById(dealId)).thenReturn(Optional.of(deal));
        when(repository.save(deal)).thenReturn(deal);

        FactoringDeal released = service.releaseReserve(dealId);

        assertEquals(ReserveStatus.RELEASED, released.getReserveStatus());
        assertEquals(new BigDecimal("200.00"), released.getReserveReleasedAmount());
    }

    @Test
    void rejectsReleaseReserveWhenDealIsNotClosed() {
        UUID dealId = UUID.randomUUID();
        FactoringDeal deal = deal(invoice(new BigDecimal("1000.00")), "80", "2");
        deal.setId(dealId);
        deal.setInvoiceAmount(new BigDecimal("1000.00"));
        deal.setFinancedAmount(new BigDecimal("800.00"));
        deal.setStatus(FactoringStatus.DISBURSED);

        when(repository.findById(dealId)).thenReturn(Optional.of(deal));

        assertThrows(ResponseStatusException.class, () -> service.releaseReserve(dealId));
        verify(repository, never()).save(any(FactoringDeal.class));
    }

    private Invoice invoice(BigDecimal amount) {
        Invoice invoice = new Invoice();
        invoice.setId(UUID.randomUUID());
        invoice.setAmount(amount);
        return invoice;
    }

    private FactoringDeal deal(Invoice invoice, String advanceRate, String feeRate) {
        FactoringDeal deal = new FactoringDeal();
        deal.setInvoice(invoice);
        deal.setInvoiceAmount(BigDecimal.ONE);
        deal.setFinancedAmount(BigDecimal.ONE);
        deal.setFee(new BigDecimal("0.01"));
        deal.setAdvanceRatePercent(new BigDecimal(advanceRate));
        deal.setFeeRatePercent(new BigDecimal(feeRate));
        return deal;
    }
}
