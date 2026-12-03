package br.com.ecommerce.unit;

import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderLifecycleUnitTest {

    @ParameterizedTest
    @CsvSource({
            "PAID, PACKING, true",
            "PACKING, SHIPPED, true",
            "PENDING, PACKING, false",
            "PENDING, SHIPPED, false",
            "PAID, SHIPPED, false",
            "SHIPPED, PACKING, false",
            "PACKING, PAID, false",
            "SHIPPED, DELIVERED, false",
            "DELIVERED, SHIPPED, false",
            "DELIVERED, PACKING, false",
            "CANCELED, PACKING, false",
            "CANCELED, PAID, false",
            "PENDING, PENDING, false",
            "PAID, PAID, false",
            "PAID, CANCELED, false",
            "PACKING, CANCELED, false",
            "PACKING, PACKING, false",
            "DELIVERED, CANCELED, false"
    })
    void adminOperationalTransitionsMustFollowForwardLifecycle(OrderStatus current, OrderStatus target, boolean expected) {
        assertEquals(expected, current.canTransitionToAdmin(target));
    }

    @Test
    void adminOperationalTransitionRejectsNullTarget() {
        for (OrderStatus status : OrderStatus.values()) {
            assertFalse(status.canTransitionToAdmin(null));
        }
    }

    @Test
    void onlyShippedOrderCanBeMarkedAsDeliveredByCustomer() {
        assertTrue(OrderStatus.SHIPPED.canDeliver());
        assertFalse(OrderStatus.PENDING.canDeliver());
        assertFalse(OrderStatus.PAID.canDeliver());
        assertFalse(OrderStatus.PACKING.canDeliver());
        assertFalse(OrderStatus.DELIVERED.canDeliver());
        assertFalse(OrderStatus.CANCELED.canDeliver());
    }

    @Test
    void cancellationPermissionsByRoleAndStatus() {
        assertTrue(OrderStatus.PENDING.isCancelableBy(Role.USER));
        assertTrue(OrderStatus.PENDING.isCancelableBy(Role.ADMIN));

        assertFalse(OrderStatus.PAID.isCancelableBy(Role.USER));
        assertTrue(OrderStatus.PAID.isCancelableBy(Role.ADMIN));

        assertFalse(OrderStatus.PACKING.isCancelableBy(Role.USER));
        assertTrue(OrderStatus.PACKING.isCancelableBy(Role.ADMIN));

        for (OrderStatus terminalOrDispatched : new OrderStatus[]{OrderStatus.SHIPPED, OrderStatus.DELIVERED, OrderStatus.CANCELED}) {
            assertFalse(terminalOrDispatched.isCancelableBy(Role.USER));
            assertFalse(terminalOrDispatched.isCancelableBy(Role.ADMIN));
        }

        for (OrderStatus status : OrderStatus.values()) {
            assertFalse(status.isCancelableBy(null));
        }
    }
}
