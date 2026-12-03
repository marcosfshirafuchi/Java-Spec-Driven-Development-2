package br.com.ecommerce.controller;

import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderController {
    private final OrderService service;

    public AdminOrderController(OrderService service) {
        this.service = service;
    }

    @GetMapping
    public Object list(@RequestParam(defaultValue = "1") int page,
                       @RequestParam(defaultValue = "20") int limit,
                       @RequestParam(defaultValue = "createdAt") String sortBy,
                       @RequestParam(defaultValue = "desc") String sortDir,
                       @RequestParam(required = false) String userId,
                       @RequestParam(required = false) OrderStatus status) {
        return service.listAdminOrders(page, limit, sortBy, sortDir, userId, status);
    }

    @GetMapping("/{id}")
    public Object getById(@PathVariable String id) {
        return Map.of("data", service.findAdminOrder(id));
    }

    @PatchMapping("/{id}/status")
    public Object updateStatus(@PathVariable String id,
                               @Valid @RequestBody OrderService.AdminOrderStatusUpdate request) {
        return Map.of("data", service.updateAdminStatus(id, request.status()));
    }
}
