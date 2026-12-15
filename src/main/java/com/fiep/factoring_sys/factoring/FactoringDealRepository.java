package com.fiep.factoring_sys.factoring;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.UUID;

public interface FactoringDealRepository
        extends JpaRepository<FactoringDeal, UUID> {

    long countByStatus(FactoringStatus status);

    boolean existsByInvoiceId(UUID invoiceId);

    boolean existsByInvoiceIdAndIdNot(UUID invoiceId, UUID id);

    @Query("""
            SELECT COALESCE(SUM(d.financedAmount), 0)
            FROM FactoringDeal d
            WHERE (d.invoice.carrier.id = :companyId
                   OR d.invoice.shipper.id = :companyId
                   OR d.invoice.company.id = :companyId)
              AND d.status <> com.fiep.factoring_sys.factoring.FactoringStatus.CLOSED
              AND (:excludedDealId IS NULL OR d.id <> :excludedDealId)
            """)
    BigDecimal sumOpenExposureByCompany(
            @Param("companyId") UUID companyId,
            @Param("excludedDealId") UUID excludedDealId);

    @Modifying
    @Query("DELETE FROM FactoringDeal d WHERE d.invoice.id = :invoiceId")
    void deleteByInvoiceId(@Param("invoiceId") UUID invoiceId);

    @Modifying
    @Query("DELETE FROM FactoringDeal d WHERE d.id = :id")
    void deleteByDealId(@Param("id") UUID id);
}
