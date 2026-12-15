package com.fiep.factoring_sys.payment;

import com.fiep.factoring_sys.storage.DocumentStorageService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService service;
    private final DocumentStorageService documentStorageService;

    @Autowired
    public PaymentController(
            PaymentService service,
            DocumentStorageService documentStorageService) {
        this.service = service;
        this.documentStorageService = documentStorageService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public Payment createPayment(
            @Valid @RequestBody Payment payment) {
        return service.createPayment(payment);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public List<Payment> getAllPayments() {
        return service.getAllPayments();
    }

    @GetMapping("/collections")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public List<PaymentCollectionItem> getCollections() {
        return service.getCollections();
    }

    @PostMapping("/sweep-overdue")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public OverdueSweepResponse sweepOverduePayments() {
        return new OverdueSweepResponse(service.sweepOverduePayments());
    }

    @PostMapping("/{id}/receipt")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public String uploadReceipt(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {
        Payment payment = service.getPaymentById(id);
        String storedPath = documentStorageService.store(file);
        payment.setReceiptPath(storedPath);
        service.save(payment);
        return "Receipt uploaded successfully";
    }

    @GetMapping("/{id}/receipt")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public ResponseEntity<Resource> getReceipt(@PathVariable UUID id) {
        Payment payment = service.getPaymentById(id);
        Resource resource = documentStorageService.load(payment.getReceiptPath());
        MediaType mediaType = documentStorageService.detectMediaType(payment.getReceiptPath());
        String filename = resource.getFilename() != null ? resource.getFilename() : "payment-receipt";

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(filename).build().toString())
                .body(resource);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public Payment updatePayment(
            @PathVariable UUID id,
            @Valid @RequestBody Payment payment) {
        return service.updatePayment(id, payment);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE_OFFICER')")
    public void deletePayment(
            @PathVariable UUID id) {
        service.deletePayment(id);
    }
}
