package com.fiep.factoring_sys.factoring;

import com.fiep.factoring_sys.invoice.Invoice;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "factoring_deals")
public class FactoringDeal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private BigDecimal invoiceAmount;

    @Column(nullable = false)
    private BigDecimal financedAmount;

    @Column(nullable = false)
    private BigDecimal fee;

    @NotNull(message = "Advance rate is required")
    @DecimalMin(value = "0.00", inclusive = false, message = "Advance rate must be greater than zero")
    @DecimalMax(value = "100.00", message = "Advance rate cannot exceed 100 percent")
    private BigDecimal advanceRatePercent;

    @NotNull(message = "Fee rate is required")
    @DecimalMin(value = "0.00", inclusive = false, message = "Fee rate must be greater than zero")
    @DecimalMax(value = "100.00", message = "Fee rate cannot exceed 100 percent")
    private BigDecimal feeRatePercent;

    @Enumerated(EnumType.STRING)
    private FactoringStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "recourse_type")
    private RecourseType recourseType = RecourseType.RECOURSE;

    @Enumerated(EnumType.STRING)
    @Column(name = "reserve_status")
    private ReserveStatus reserveStatus;

    @Column(name = "reserve_released_amount")
    private BigDecimal reserveReleasedAmount;

    @Column(name = "reserve_released_at")
    private LocalDateTime reserveReleasedAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "disbursed_by")
    private String disbursedBy;

    @Column(name = "disbursed_at")
    private LocalDateTime disbursedAt;

    @Column(name = "payout_reference")
    private String payoutReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pricing_rule_id")
    private com.fiep.factoring_sys.pricing.PricingRule pricingRule;

    @Column(name = "pricing_rule_name")
    private String pricingRuleName;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id")
    private Invoice invoice;

    public com.fiep.factoring_sys.pricing.PricingRule getPricingRule() {
        return pricingRule;
    }

    public void setPricingRule(com.fiep.factoring_sys.pricing.PricingRule pricingRule) {
        this.pricingRule = pricingRule;
        if (pricingRule != null && (this.pricingRuleName == null || this.pricingRuleName.isBlank())) {
            this.pricingRuleName = pricingRule.getName();
        }
    }

    public String getPricingRuleName() {
        if (pricingRuleName != null && !pricingRuleName.isBlank()) {
            return pricingRuleName;
        }
        return pricingRule != null ? pricingRule.getName() : "Custom";
    }

    public void setPricingRuleName(String pricingRuleName) {
        this.pricingRuleName = pricingRuleName;
    }

    public BigDecimal getInvoiceAmount() {
        return invoiceAmount;
    }

    public void setInvoiceAmount(BigDecimal invoiceAmount) {
        this.invoiceAmount = invoiceAmount;
    }

    public BigDecimal getFinancedAmount() {
        return financedAmount;
    }

    public void setFinancedAmount(BigDecimal financedAmount) {
        this.financedAmount = financedAmount;
    }

    public BigDecimal getFee() {
        return fee;
    }

    public void setFee(BigDecimal fee) {
        this.fee = fee;
    }

    public BigDecimal getAdvanceRatePercent() {
        return advanceRatePercent;
    }

    public void setAdvanceRatePercent(BigDecimal advanceRatePercent) {
        this.advanceRatePercent = advanceRatePercent;
    }

    public BigDecimal getFeeRatePercent() {
        return feeRatePercent;
    }

    public void setFeeRatePercent(BigDecimal feeRatePercent) {
        this.feeRatePercent = feeRatePercent;
    }

    public BigDecimal getNetDisbursement() {
        if (financedAmount == null || fee == null) {
            return null;
        }
        return financedAmount.subtract(fee);
    }

    public BigDecimal getReserveAmount() {
        if (invoiceAmount == null || financedAmount == null) {
            return null;
        }
        return invoiceAmount.subtract(financedAmount).max(BigDecimal.ZERO);
    }

    public FactoringStatus getStatus() {
        return status;
    }

    public void setStatus(FactoringStatus status) {
        this.status = status;
    }

    public RecourseType getRecourseType() {
        return recourseType != null ? recourseType : RecourseType.RECOURSE;
    }

    public void setRecourseType(RecourseType recourseType) {
        this.recourseType = recourseType != null ? recourseType : RecourseType.RECOURSE;
    }

    public ReserveStatus getReserveStatus() {
        if (reserveStatus != null) {
            return reserveStatus;
        }
        BigDecimal reserve = getReserveAmount();
        if (reserve == null || reserve.signum() <= 0) {
            return ReserveStatus.NOT_APPLICABLE;
        }
        return ReserveStatus.HELD;
    }

    public void setReserveStatus(ReserveStatus reserveStatus) {
        this.reserveStatus = reserveStatus;
    }

    public BigDecimal getReserveReleasedAmount() {
        return reserveReleasedAmount;
    }

    public void setReserveReleasedAmount(BigDecimal reserveReleasedAmount) {
        this.reserveReleasedAmount = reserveReleasedAmount;
    }

    public LocalDateTime getReserveReleasedAt() {
        return reserveReleasedAt;
    }

    public void setReserveReleasedAt(LocalDateTime reserveReleasedAt) {
        this.reserveReleasedAt = reserveReleasedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(String approvedBy) {
        this.approvedBy = approvedBy;
    }

    public String getDisbursedBy() {
        return disbursedBy;
    }

    public void setDisbursedBy(String disbursedBy) {
        this.disbursedBy = disbursedBy;
    }

    public LocalDateTime getDisbursedAt() {
        return disbursedAt;
    }

    public void setDisbursedAt(LocalDateTime disbursedAt) {
        this.disbursedAt = disbursedAt;
    }

    public String getPayoutReference() {
        return payoutReference;
    }

    public void setPayoutReference(String payoutReference) {
        this.payoutReference = payoutReference;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Invoice getInvoice() {
        return invoice;
    }

    public void setInvoice(Invoice invoice) {
        this.invoice = invoice;
    }
}
