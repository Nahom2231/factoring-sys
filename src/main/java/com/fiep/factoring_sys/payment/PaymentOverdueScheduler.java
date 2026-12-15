package com.fiep.factoring_sys.payment;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentOverdueScheduler {

    private final PaymentService paymentService;

    public PaymentOverdueScheduler(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @Scheduled(
            fixedDelayString = "${fiep.payments.overdue-sweep-delay:PT6H}",
            initialDelayString = "${fiep.payments.overdue-sweep-initial-delay:PT1M}")
    public void runAutomaticOverdueSweep() {
        long updated = paymentService.sweepOverduePayments();
        if (updated > 0) {
            System.out.println(">>> Automatic overdue sweep marked " + updated + " payments OVERDUE.");
        }
    }
}
