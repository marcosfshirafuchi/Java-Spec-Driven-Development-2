package br.com.ecommerce.service;

import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Payment;
import br.com.ecommerce.model.PaymentStatus;
import br.com.ecommerce.model.PurchaseOrder;
import br.com.ecommerce.repository.PaymentRepository;
import br.com.ecommerce.repository.PurchaseOrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final OrderService orders;
    private final PurchaseOrderRepository orderRepo;

    public PaymentService(PaymentRepository p, OrderService o, PurchaseOrderRepository r) {
        payments = p;
        orders = o;
        orderRepo = r;
    }

    public record PaymentResponse(
            String id,
            String orderId,
            OrderStatus orderStatus,
            PaymentStatus status,
            String externalId,
            Instant createdAt,
            Instant updatedAt) {
    }

    @Transactional
    public PaymentResponse create(String orderId, String userId) {
        // Trava o pedido antes de consultar/criar pagamento para manter ordem única de locks (PurchaseOrder -> Payment)
        PurchaseOrder o = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));
        if (!o.user.id.equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Acesso negado");
        }
        Payment payment = payments.findByOrderIdForUpdate(orderId).orElseGet(() -> {
            if (o.status != OrderStatus.PENDING) {
                throw new ApiException(HttpStatus.CONFLICT, "Pedido não aceita criação de pagamento no estado " + o.status);
            }
            Payment p = new Payment();
            p.order = o;
            return payments.saveAndFlush(p);
        });
        return toResponse(payment, o.status);
    }

    @Transactional
    public PaymentResponse confirm(String id, String userId, String key) {
        if (key == null || key.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Idempotency-Key obrigatório");
        }
        String orderId = payments.findOrderIdById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pagamento não encontrado"));
        // Adquire lock em PurchaseOrder antes de Payment (mesma ordem de OrderService.cancelOrder) para evitar deadlocks
        PurchaseOrder order = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));
        if (!order.user.id.equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Acesso negado");
        }
        Payment p = payments.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pagamento não encontrado"));

        if (p.status == PaymentStatus.PAID && order.status != OrderStatus.CANCELED) {
            return toResponse(p, order.status);
        }
        if (order.status != OrderStatus.PENDING || p.status != PaymentStatus.AWAITING_CONFIRMATION) {
            throw new ApiException(HttpStatus.CONFLICT, "Pagamento ou pedido não pode ser confirmado no estado atual");
        }

        p.status = PaymentStatus.PAID;
        p.idempotencyKey = key;
        p.updatedAt = Instant.now();
        order.status = OrderStatus.PAID;
        order.updatedAt = Instant.now();
        orderRepo.saveAndFlush(order);
        Payment saved = payments.saveAndFlush(p);
        return toResponse(saved, order.status);
    }

    @Transactional
    public OrderService.OrderResponse cancel(String id, String userId, String role) {
        Payment p = payments.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pagamento não encontrado"));
        return orders.cancelOrder(p.order.id, userId, role, null);
    }

    @Transactional
    public PaymentResponse confirmRefund(String id) {
        Payment p = payments.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pagamento não encontrado"));
        if (p.status.isAlreadyRefunded()) {
            return toResponse(p, p.order.status);
        }
        if (!p.status.canConfirmRefund()) {
            throw new ApiException(HttpStatus.CONFLICT, "Pagamento não está aguardando estorno");
        }
        p.status = PaymentStatus.REFUNDED;
        p.updatedAt = Instant.now();
        Payment saved = payments.save(p);
        return toResponse(saved, p.order.status);
    }

    private PaymentResponse toResponse(Payment p, OrderStatus orderStatus) {
        return new PaymentResponse(
                p.id,
                p.order.id,
                orderStatus,
                p.status,
                p.externalId,
                p.createdAt,
                p.updatedAt
        );
    }
}
