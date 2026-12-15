package com.fiep.factoring_sys.invoice;

import com.fiep.factoring_sys.storage.DocumentStorageService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final DocumentStorageService documentStorageService;
    private final InvoiceRepository invoiceRepository;

    @Autowired
    public InvoiceController(
            InvoiceService invoiceService,
            DocumentStorageService documentStorageService,
            InvoiceRepository invoiceRepository) {
        this.invoiceService = invoiceService;
        this.documentStorageService = documentStorageService;
        this.invoiceRepository = invoiceRepository;
    }

    @PostMapping
    public Invoice createInvoice(
            @Valid @RequestBody Invoice invoice) {
        return invoiceService.createInvoice(invoice);
    }

    @GetMapping
    public List<Invoice> getAllInvoices() {
        return invoiceService.getAllInvoices();
    }

    @PutMapping("/{id}")
    public Invoice updateInvoice(
            @PathVariable UUID id,
            @Valid @RequestBody Invoice invoice) {
        return invoiceService.updateInvoice(id, invoice);
    }

    @DeleteMapping("/{id}")
    public void deleteInvoice(@PathVariable UUID id) {
        invoiceService.deleteInvoice(id);
    }

    @PostMapping("/{id}/verify")
    public Invoice verifyInvoice(@PathVariable UUID id) {
        return invoiceService.verifyInvoice(id);
    }

    @PostMapping("/{id}/upload")
    public String uploadInvoiceDocument(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {
        Invoice invoice = invoiceService.getInvoiceById(id);
        String candidateHash = documentStorageService.computeSha256(file);
        if (invoiceRepository.existsByDocumentHashAndIdNot(candidateHash, id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This document matches an already uploaded invoice.");
        }

        DocumentStorageService.StoredDocument stored = documentStorageService.storeWithHash(file);
        invoice.setDocumentPath(stored.path());
        invoice.setDocumentHash(stored.sha256());
        invoiceService.save(invoice);

        return "Invoice document uploaded successfully";
    }

    @GetMapping("/{id}/document")
    public ResponseEntity<Resource> getInvoiceDocument(@PathVariable UUID id) {
        Invoice invoice = invoiceService.getInvoiceById(id);
        Resource resource = documentStorageService.load(invoice.getDocumentPath());
        MediaType mediaType = documentStorageService.detectMediaType(invoice.getDocumentPath());
        String filename = resource.getFilename() != null ? resource.getFilename() : "invoice-document";

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(filename).build().toString())
                .body(resource);
    }
}