package br.com.ecommerce.service;

import br.com.ecommerce.model.DeliveryAddress;
import br.com.ecommerce.model.OrderItem;
import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Payment;
import br.com.ecommerce.model.PaymentStatus;
import br.com.ecommerce.model.Product;
import br.com.ecommerce.model.ProductStatus;
import br.com.ecommerce.model.PurchaseOrder;
import br.com.ecommerce.model.Role;
import br.com.ecommerce.repository.PaymentRepository;
import br.com.ecommerce.repository.ProductRepository;
import br.com.ecommerce.repository.PurchaseOrderRepository;
import br.com.ecommerce.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "updatedAt", "totalValue", "status");

    private final PurchaseOrderRepository orders;
    private final ProductRepository products;
    private final UserRepository users;
    private final PaymentRepository payments;
    private final CartService carts;

    public OrderService(PurchaseOrderRepository o,
                        ProductRepository p,
                        UserRepository u,
                        PaymentRepository pay,
                        CartService c) {
        orders = o;
        products = p;
        users = u;
        payments = pay;
        carts = c;
    }

    public record DeliveryAddressInput(
            @NotBlank String recipientName,
            @NotBlank String zipCode,
            @NotBlank String street,
            @NotBlank String number,
            String complement,
            @NotBlank String neighborhood,
            @NotBlank String city,
            @NotBlank String state,
            @NotBlank String country) {
    }

    public record CheckoutRequest(@NotNull @Valid DeliveryAddressInput deliveryAddress) {
    }

    public record AdminOrderStatusUpdate(@NotNull OrderStatus status) {
    }

    public record DeliveryAddressResponse(
            String id,
            String recipientName,
            String zipCode,
            String street,
            String number,
            String complement,
            String neighborhood,
            String city,
            String state,
            String country,
            Instant createdAt) {
    }

    public record OrderItemResponse(
            String id,
            String productId,
            String productName,
            String productSku,
            int quantity,
            BigDecimal price) {
    }

    public record PaymentSummaryResponse(
            String id,
            PaymentStatus status,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record OrderResponse(
            String id,
            String userId,
            String userName,
            String userEmail,
            OrderStatus status,
            BigDecimal totalValue,
            DeliveryAddressResponse deliveryAddress,
            List<OrderItemResponse> items,
            PaymentSummaryResponse payment,
            Instant createdAt,
            Instant updatedAt) {
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> list(String userId) {
        List<PurchaseOrder> userOrders = orders.findByUserIdOrderByCreatedAtDesc(userId);
        return toResponseList(userOrders);
    }

    public PurchaseOrder find(String id) {
        return orders.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));
    }

    @Transactional(readOnly = true)
    public OrderResponse findAdminOrder(String id) {
        PurchaseOrder order = orders.findWithDetailsById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));
        Payment payment = payments.findByOrderId(order.id).orElse(null);
        return toResponse(order, payment);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> listAdminOrders(int page,
                                               int limit,
                                               String sortBy,
                                               String sortDir,
                                               String userId,
                                               OrderStatus status) {
        int safePage = Math.max(1, page);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String safeSortBy = (sortBy != null && ALLOWED_SORT_FIELDS.contains(sortBy)) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, safeSortBy).and(Sort.by(Sort.Direction.ASC, "id"));
        Pageable pageable = PageRequest.of(safePage - 1, safeLimit, sort);

        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (userId != null && !userId.isBlank()) {
                predicates.add(cb.equal(root.get("user").get("id"), userId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<PurchaseOrder> result = orders.findAll(spec, pageable);
        List<OrderResponse> data = toResponseList(result.getContent());
        return Map.of(
                "data", data,
                "pagination", Map.of(
                        "page", safePage,
                        "limit", safeLimit,
                        "totalItems", result.getTotalElements(),
                        "totalPages", result.getTotalPages()
                )
        );
    }

    @Transactional
    public OrderResponse checkout(String userId, CheckoutRequest request) {
        if (request == null || request.deliveryAddress() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Endereço de entrega é obrigatório");
        }
        List<CartService.CartItem> cart = carts.get(userId).items();
        if (cart.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Carrinho vazio");
        }

        PurchaseOrder order = new PurchaseOrder();
        order.user = users.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Usuário não encontrado"));
        order.deliveryAddress = buildDeliveryAddress(request.deliveryAddress());

        // Ordena por productId para adquirir locks pessimistas em ordem determinística e evitar deadlocks
        List<CartService.CartItem> sortedItems = cart.stream()
                .sorted(Comparator.comparing(CartService.CartItem::productId))
                .toList();

        for (var item : sortedItems) {
            Product p = products.findByIdForUpdate(item.productId())
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Produto não existe mais"));
            if (p.status != ProductStatus.ACTIVE || p.stock < item.quantity()) {
                throw new ApiException(HttpStatus.CONFLICT, "Produto indisponível ou estoque insuficiente: " + p.name);
            }
            p.stock -= item.quantity();
            p.updatedAt = Instant.now();
            products.save(p);

            OrderItem oi = new OrderItem();
            oi.order = order;
            oi.product = p;
            oi.quantity = item.quantity();
            oi.price = p.price;
            order.items.add(oi);
            order.totalValue = order.totalValue.add(p.price.multiply(BigDecimal.valueOf(item.quantity())));
        }

        PurchaseOrder saved = orders.saveAndFlush(order);
        carts.clear(userId);
        return toResponse(saved, null);
    }

    @Transactional
    public OrderResponse updateAdminStatus(String orderId, OrderStatus targetStatus) {
        if (targetStatus == OrderStatus.DELIVERED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Apenas o cliente titular pode confirmar a entrega do pedido");
        }
        if (targetStatus != OrderStatus.PACKING && targetStatus != OrderStatus.SHIPPED) {
            throw new ApiException(HttpStatus.CONFLICT, "Transição administrativa suporta apenas PACKING e SHIPPED");
        }

        PurchaseOrder order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));

        if (!order.status.canTransitionToAdmin(targetStatus)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Transição inválida de " + order.status + " para " + targetStatus);
        }

        order.status = targetStatus;
        order.updatedAt = Instant.now();
        PurchaseOrder saved = orders.saveAndFlush(order);
        Payment payment = payments.findByOrderId(saved.id).orElse(null);
        return toResponse(saved, payment);
    }

    @Transactional
    public OrderResponse markDelivered(String orderId, String userId, String role) {
        PurchaseOrder order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));

        if (!Role.USER.name().equals(role) || !order.user.id.equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Apenas o cliente titular pode confirmar o recebimento");
        }
        if (!order.status.canDeliver()) {
            throw new ApiException(HttpStatus.CONFLICT, "Pedido só pode ser marcado como entregue quando estiver em SHIPPED");
        }

        order.status = OrderStatus.DELIVERED;
        order.updatedAt = Instant.now();
        PurchaseOrder saved = orders.saveAndFlush(order);
        Payment payment = payments.findByOrderId(saved.id).orElse(null);
        return toResponse(saved, payment);
    }

    @Transactional
    public OrderResponse cancelOrder(String orderId, String requesterId, String role, Map<String, Object> body) {
        if (body != null && !body.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Cancelamento parcial não é permitido; apenas o pedido inteiro pode ser cancelado");
        }

        PurchaseOrder order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Pedido não encontrado"));

        Role requesterRole = parseRole(role);
        if (requesterRole == Role.USER && !order.user.id.equals(requesterId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Acesso negado");
        }

        if (order.status == OrderStatus.SHIPPED || order.status == OrderStatus.DELIVERED || order.status == OrderStatus.CANCELED) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Pedido no estado " + order.status + " não pode ser cancelado");
        }

        if (!order.status.isCancelableBy(requesterRole)) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Apenas administradores podem cancelar pedidos após confirmação de pagamento");
        }

        if (order.status.restoresStockOnCancel()) {
            List<OrderItem> sortedItems = order.items.stream()
                    .sorted(Comparator.comparing(oi -> oi.product.id))
                    .toList();
            for (OrderItem item : sortedItems) {
                Product p = products.findByIdForUpdate(item.product.id)
                        .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Produto não encontrado para restauração"));
                p.stock += item.quantity;
                p.updatedAt = Instant.now();
                products.save(p);
            }
        }

        order.status = OrderStatus.CANCELED;
        order.updatedAt = Instant.now();
        PurchaseOrder savedOrder = orders.saveAndFlush(order);

        Payment payment = payments.findByOrderIdForUpdate(savedOrder.id).orElse(null);
        if (payment != null) {
            payment.status = payment.status.statusOnOrderCancellation();
            payment.updatedAt = Instant.now();
            payment = payments.saveAndFlush(payment);
        }

        return toResponse(savedOrder, payment);
    }

    private DeliveryAddress buildDeliveryAddress(DeliveryAddressInput input) {
        DeliveryAddress address = new DeliveryAddress();
        address.recipientName = input.recipientName().trim();
        address.zipCode = input.zipCode().trim();
        address.street = input.street().trim();
        address.number = input.number().trim();
        address.complement = (input.complement() == null || input.complement().isBlank())
                ? null
                : input.complement().trim();
        address.neighborhood = input.neighborhood().trim();
        address.city = input.city().trim();
        address.state = input.state().trim();
        address.country = input.country().trim();
        return address;
    }

    private Role parseRole(String role) {
        try {
            return Role.valueOf(role);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Acesso negado");
        }
    }

    private List<OrderResponse> toResponseList(List<PurchaseOrder> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<String> orderIds = list.stream().map(o -> o.id).toList();
        Map<String, Payment> paymentByOrder = payments.findByOrderIdIn(orderIds).stream()
                .collect(Collectors.toMap(p -> p.order.id, Function.identity()));
        return list.stream()
                .map(o -> toResponse(o, paymentByOrder.get(o.id)))
                .toList();
    }

    private OrderResponse toResponse(PurchaseOrder order, Payment payment) {
        DeliveryAddress addr = order.deliveryAddress;
        DeliveryAddressResponse addressResponse = addr == null ? null : new DeliveryAddressResponse(
                addr.id,
                addr.recipientName,
                addr.zipCode,
                addr.street,
                addr.number,
                addr.complement,
                addr.neighborhood,
                addr.city,
                addr.state,
                addr.country,
                addr.createdAt
        );
        List<OrderItemResponse> itemResponses = order.items.stream()
                .map(oi -> new OrderItemResponse(
                        oi.id,
                        oi.product.id,
                        oi.product.name,
                        oi.product.sku,
                        oi.quantity,
                        oi.price
                ))
                .toList();
        PaymentSummaryResponse paymentResponse = payment == null ? null : new PaymentSummaryResponse(
                payment.id,
                payment.status,
                payment.createdAt,
                payment.updatedAt
        );
        return new OrderResponse(
                order.id,
                order.user.id,
                order.user.name,
                order.user.email,
                order.status,
                order.totalValue,
                addressResponse,
                itemResponses,
                paymentResponse,
                order.createdAt,
                order.updatedAt
        );
    }
}
