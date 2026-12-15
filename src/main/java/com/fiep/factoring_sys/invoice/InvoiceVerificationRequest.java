package com.fiep.factoring_sys.invoice;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InvoiceVerificationRequest(
        UUID invoiceId,
        String invoiceNumber,
        String buyerName,
        BigDecimal amount,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
        LocalDate dueDate) {
}
