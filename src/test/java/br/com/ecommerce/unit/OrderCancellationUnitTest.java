package br.com.ecommerce.unit;

import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.PaymentStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderCancellationUnitTest {

    @Test
    void stockRestorationIsAllowedOnlyForPendingPaidAndPacking() {
        assertTrue(OrderStatus.PENDING.restoresStockOnCancel());
        assertTrue(OrderStatus.PAID.restoresStockOnCancel());
        assertTrue(OrderStatus.PACKING.restoresStockOnCancel());

        assertFalse(OrderStatus.SHIPPED.restoresStockOnCancel());
        assertFalse(OrderStatus.DELIVERED.restoresStockOnCancel());
        assertFalse(OrderStatus.CANCELED.restoresStockOnCancel());
    }

    @Test
    void paymentTargetStatusOnOrderCancellationFollowsConfirmationState() {
        assertEquals(PaymentStatus.CANCELED, PaymentStatus.AWAITING_CONFIRMATION.statusOnOrderCancellation());
        assertEquals(PaymentStatus.REFUND_PENDING, PaymentStatus.PAID.statusOnOrderCancellation());
        assertEquals(PaymentStatus.CANCELED, PaymentStatus.CANCELED.statusOnOrderCancellation());
        assertEquals(PaymentStatus.REFUND_PENDING, PaymentStatus.REFUND_PENDING.statusOnOrderCancellation());
        assertEquals(PaymentStatus.REFUNDED, PaymentStatus.REFUNDED.statusOnOrderCancellation());
    }

    @Test
    void refundConfirmationAllowedOnlyFromRefundPendingAndIdempotentOnRefunded() {
        assertTrue(PaymentStatus.REFUND_PENDING.canConfirmRefund());
        assertTrue(PaymentStatus.REFUNDED.isAlreadyRefunded());

        assertFalse(PaymentStatus.AWAITING_CONFIRMATION.canConfirmRefund());
        assertFalse(PaymentStatus.PAID.canConfirmRefund());
        assertFalse(PaymentStatus.CANCELED.canConfirmRefund());
    }
}
