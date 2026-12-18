package com.paylink.adapters.biller;

import com.paylink.application.port.out.BillerGatewayPort;
import org.springframework.stereotype.Component;

/**
 * NetCo outbound adapter (Internet - Daily Batch CSV).
 * Per FR-15 Conflict 3, NetCo has no live inquiry or 10s sync timeout; batch CSV files are
 * processed nightly via /api/reconciliation/settlement-files.
 */
@Component
public class NetCoAdapter implements BillerGatewayPort {

    public static final String CODE = "NETCO";

    @Override
    public String billerCode() {
        return CODE;
    }

    @Override
    public String protocol() {
        return "BATCH_CSV";
    }

    @Override
    public BillerInquiryResult inquire(BillerInquiryCommand command) {
        return new BillerInquiryResult(
                false, null, null, "NetCo does not support live bill inquiry (batch CSV only)");
    }

    @Override
    public BillerPaymentResult pay(BillerPaymentCommand command) {
        return new BillerPaymentResult(
                BillerPaymentResult.Status.PENDING_ASYNC,
                "BATCH-" + command.paymentReference(),
                "QUEUED_FOR_DAILY_CSV",
                null);
    }

    @Override
    public BillerPaymentResult queryStatus(String paymentReference) {
        return new BillerPaymentResult(
                BillerPaymentResult.Status.UNKNOWN,
                null,
                null,
                "NetCo status is resolved via daily settlement CSV reconciliation");
    }
}
