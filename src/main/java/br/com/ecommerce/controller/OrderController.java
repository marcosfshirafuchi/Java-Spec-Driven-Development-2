package br.com.ecommerce.controller;

import br.com.ecommerce.service.ApiException;
import br.com.ecommerce.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {
    private final OrderService service;

    public OrderController(OrderService s) {
        service = s;
    }

    @GetMapping
    public Object list(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("data", service.list(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Object checkout(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OrderService.CheckoutRequest request) {
        return Map.of("data", service.checkout(jwt.getSubject(), request));
    }

    @PostMapping("/{id}/deliver")
    public Object deliver(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return Map.of("data", service.markDelivered(id, jwt.getSubject(), jwt.getClaimAsString("role")));
    }

    @PostMapping("/{id}/cancel")
    public Object cancel(@AuthenticationPrincipal Jwt jwt,
                         @PathVariable String id,
                         @RequestBody(required = false) Map<String, Object> body) {
        return Map.of("data", service.cancelOrder(id, jwt.getSubject(), jwt.getClaimAsString("role"), body));
    }

    @PostMapping("/{id}/items/{itemId}/cancel")
    public Object rejectPartialCancel(@PathVariable String id, @PathVariable String itemId) {
        throw new ApiException(HttpStatus.BAD_REQUEST,
                "Cancelamento parcial não é permitido; apenas o pedido inteiro pode ser cancelado");
    }
}
