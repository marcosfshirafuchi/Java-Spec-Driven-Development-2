package br.com.ecommerce.controller;

import br.com.ecommerce.service.PaymentService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/payments")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {
    private final PaymentService service;

    public AdminPaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping("/{id}/refund")
    public Object confirmRefund(@PathVariable String id) {
        return Map.of("data", service.confirmRefund(id));
    }
}
