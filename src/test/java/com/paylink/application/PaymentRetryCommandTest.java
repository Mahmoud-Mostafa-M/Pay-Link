package com.paylink.application;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.adapters.persistence.PaymentPersistenceAdapter;
import com.paylink.application.retry.PaymentRetryScheduler;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentRetryCommandTest {
    @Test
    void schedulerShouldExecuteACommandForEachDuePayment() {
        PaymentPersistenceAdapter persistence = mock(PaymentPersistenceAdapter.class);
        PaymentService service = mock(PaymentService.class);
        when(persistence.findDuePaymentReferences(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(100)))
                .thenReturn(List.of("PL-1", "PL-2"));
        new PaymentRetryScheduler(persistence, service).dispatchDueRetries();
        verify(service).retryQuery("PL-1");
        verify(service).retryQuery("PL-2");
    }
}
