package br.com.ecommerce.unit;

import br.com.ecommerce.service.OrderService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryAddressValidationUnitTest {

    private static Validator validator;

    @BeforeAll
    static void setupValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void acceptsValidAddressWithNullOrBlankComplement() {
        var withNull = new OrderService.CheckoutRequest(new OrderService.DeliveryAddressInput(
                "João Silva", "01310-100", "Av. Paulista", "1000", null,
                "Bela Vista", "São Paulo", "SP", "Brasil"));
        var withBlank = new OrderService.CheckoutRequest(new OrderService.DeliveryAddressInput(
                "João Silva", "01310-100", "Av. Paulista", "1000", "   ",
                "Bela Vista", "São Paulo", "SP", "Brasil"));

        assertTrue(validator.validate(withNull).isEmpty());
        assertTrue(validator.validate(withBlank).isEmpty());
    }

    @Test
    void rejectsCheckoutRequestWithoutDeliveryAddress() {
        var req = new OrderService.CheckoutRequest(null);
        Set<ConstraintViolation<OrderService.CheckoutRequest>> violations = validator.validate(req);
        assertFalse(violations.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "recipientName", "zipCode", "street", "number",
            "neighborhood", "city", "state", "country"
    })
    void rejectsWhenAnyRequiredAddressFieldIsBlank(String missingField) {
        var input = new OrderService.DeliveryAddressInput(
                "recipientName".equals(missingField) ? " " : "João Silva",
                "zipCode".equals(missingField) ? "" : "01310-100",
                "street".equals(missingField) ? null : "Av. Paulista",
                "number".equals(missingField) ? " " : "1000",
                "Apto 12",
                "neighborhood".equals(missingField) ? "" : "Bela Vista",
                "city".equals(missingField) ? null : "São Paulo",
                "state".equals(missingField) ? " " : "SP",
                "country".equals(missingField) ? "" : "Brasil"
        );
        var req = new OrderService.CheckoutRequest(input);
        assertFalse(validator.validate(req).isEmpty());
    }
}
