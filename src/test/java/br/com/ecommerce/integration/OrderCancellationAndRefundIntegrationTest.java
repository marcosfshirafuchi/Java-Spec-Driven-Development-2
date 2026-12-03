package br.com.ecommerce.integration;

import br.com.ecommerce.model.Category;
import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Payment;
import br.com.ecommerce.model.PaymentStatus;
import br.com.ecommerce.model.Product;
import br.com.ecommerce.model.ProductStatus;
import br.com.ecommerce.model.Role;
import br.com.ecommerce.model.User;
import br.com.ecommerce.repository.PaymentRepository;
import br.com.ecommerce.repository.ProductRepository;
import br.com.ecommerce.repository.PurchaseOrderRepository;
import br.com.ecommerce.support.TestDataHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderCancellationAndRefundIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TestDataHelper helper;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private PurchaseOrderRepository orderRepository;
    @Autowired
    private PaymentRepository paymentRepository;

    private User admin;
    private User customer;
    private User otherCustomer;
    private Product productA;
    private Product productB;

    @BeforeEach
    void setup() {
        helper.cleanDatabase();
        admin = helper.createUser("Admin", "admin@cancel.com", Role.ADMIN);
        customer = helper.createUser("Cliente", "cliente@cancel.com", Role.USER);
        otherCustomer = helper.createUser("Outro", "outro@cancel.com", Role.USER);
        helper.clearCart(customer);
        helper.clearCart(otherCustomer);
        Category category = helper.createCategory("Hardware");
        productA = helper.createProduct(category, "Teclado", new BigDecimal("250.00"), 10, ProductStatus.ACTIVE);
        productB = helper.createProduct(category, "Mouse", new BigDecimal("150.00"), 5, ProductStatus.ACTIVE);
    }

    private String checkoutTwoItems(User user, int qtyA, int qtyB) throws Exception {
        helper.addItemToCart(user, productA, qtyA);
        helper.addItemToCart(user, productB, qtyB);
        String json = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).path("data").path("id").asText();
    }

    private String createPayment(User user, String orderId) throws Exception {
        String json = mockMvc.perform(post("/api/v1/payments")
                        .header("Authorization", helper.bearerToken(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("orderId", orderId))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).path("data").path("id").asText();
    }

    private void confirmPayment(User user, String paymentId, String key) throws Exception {
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                        .header("Authorization", helper.bearerToken(user))
                        .header("Idempotency-Key", key))
                .andExpect(status().isOk());
    }

    @Test
    void customerCancelsPendingOrderWithUnconfirmedPaymentAndRestoresStockOnce() throws Exception {
        String orderId = checkoutTwoItems(customer, 2, 1);
        String paymentId = createPayment(customer, orderId);

        assertEquals(8, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(4, productRepository.findById(productB.id).orElseThrow().stock);

        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("CANCELED")))
                .andExpect(jsonPath("$.data.payment.status", is("CANCELED")));

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
        assertEquals(PaymentStatus.CANCELED, paymentRepository.findById(paymentId).orElseThrow().status);

        // Segunda tentativa em pedido já CANCELED é proibida e não altera estoque
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isConflict());

        // Tentativa de pagar pedido CANCELED é proibida
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                        .header("Authorization", helper.bearerToken(customer))
                        .header("Idempotency-Key", "late-pay"))
                .andExpect(status().isConflict());

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
    }

    @Test
    void adminCancelsPendingOrderWithoutPaymentAndRestoresStock() throws Exception {
        String orderId = checkoutTwoItems(customer, 3, 2);

        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("CANCELED")));

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
    }

    @Test
    void paidOrderCannotBeCanceledByCustomerButAdminCancelsWithRefundPendingAndSimulatedRefund() throws Exception {
        String orderId = checkoutTwoItems(customer, 4, 1);
        String paymentId = createPayment(customer, orderId);
        confirmPayment(customer, paymentId, "pay-1");

        // Cliente não pode cancelar pedido PAID
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isForbidden());

        // Nem via /payments/{id}/cancel
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/cancel")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isForbidden());

        assertEquals(6, productRepository.findById(productA.id).orElseThrow().stock);

        // ADMIN cancela pedido PAID -> pedido CANCELED, pagamento REFUND_PENDING, estoque restaurado
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("CANCELED")))
                .andExpect(jsonPath("$.data.payment.status", is("REFUND_PENDING")));

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);

        // USER não pode confirmar estorno simulado
        mockMvc.perform(post("/api/v1/admin/payments/" + paymentId + "/refund")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isForbidden());

        // ADMIN confirma estorno simulado (REFUND_PENDING -> REFUNDED) sem alterar estoque
        mockMvc.perform(post("/api/v1/admin/payments/" + paymentId + "/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("REFUNDED")));

        // Repetição do estorno em REFUNDED é idempotente sem efeitos colaterais
        mockMvc.perform(post("/api/v1/admin/payments/" + paymentId + "/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("REFUNDED")));

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
    }

    @Test
    void packingOrderCanBeCanceledOnlyByAdminAndRestoresStock() throws Exception {
        String orderId = checkoutTwoItems(customer, 2, 2);
        String paymentId = createPayment(customer, orderId);
        confirmPayment(customer, paymentId, "pay-pack");

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isOk());

        // Cliente bloqueado em PACKING
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isForbidden());

        // ADMIN cancela em PACKING
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("CANCELED")))
                .andExpect(jsonPath("$.data.payment.status", is("REFUND_PENDING")));

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
    }

    @Test
    void shippedAndDeliveredOrdersCannotBeCanceledAndStockIsNotRestored() throws Exception {
        String orderId = checkoutTwoItems(customer, 2, 1);
        String paymentId = createPayment(customer, orderId);
        confirmPayment(customer, paymentId, "pay-ship");

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SHIPPED"))))
                .andExpect(status().isOk());

        // Bloqueado em SHIPPED mesmo para ADMIN
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        assertEquals(8, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(4, productRepository.findById(productB.id).orElseThrow().stock);

        // Entrega e tenta cancelar em DELIVERED
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        assertEquals(OrderStatus.DELIVERED, orderRepository.findById(orderId).orElseThrow().status);
        assertEquals(8, productRepository.findById(productA.id).orElseThrow().stock);
    }

    @Test
    void partialCancellationAndRefundOutsideRefundPendingAreRejected() throws Exception {
        String orderId = checkoutTwoItems(customer, 2, 1);
        String paymentId = createPayment(customer, orderId);

        // Tentativa de estorno em pagamento AWAITING_CONFIRMATION -> 409
        mockMvc.perform(post("/api/v1/admin/payments/" + paymentId + "/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        // Cancelamento sem autenticação -> 401
        mockMvc.perform(delete("/api/v1/orders/" + orderId))
                .andExpect(status().isUnauthorized());

        // Endpoint legado POST /orders/{id}/cancel removido -> 4xx sem alterar o pedido
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().is4xxClientError());

        // Tentativa de cancelamento parcial via payload -> 400
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("itemIds", List.of("item-1")))))
                .andExpect(status().isBadRequest());

        // Tentativa de cancelamento parcial via rota de item -> 400
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/items/item-1/cancel")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isBadRequest());

        // Outro cliente não pode cancelar pedido PENDING de terceiros
        mockMvc.perform(delete("/api/v1/orders/" + orderId)
                        .header("Authorization", helper.bearerToken(otherCustomer)))
                .andExpect(status().isForbidden());

        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        assertEquals(PaymentStatus.AWAITING_CONFIRMATION, payment.status);
        assertEquals(OrderStatus.PENDING, orderRepository.findById(orderId).orElseThrow().status);
        assertEquals(8, productRepository.findById(productA.id).orElseThrow().stock);
    }

    @Test
    void paymentCancelRouteAndNotFoundOrInvalidRefundCasesAreHandledProperly() throws Exception {
        // IDs inexistentes -> 404
        mockMvc.perform(delete("/api/v1/orders/id-inexistente")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/admin/payments/id-inexistente/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isNotFound());

        // Pedido cancelado sem pagamento não aceita criação posterior de pagamento (409)
        String canceledOrderId = checkoutTwoItems(customer, 1, 1);
        mockMvc.perform(delete("/api/v1/orders/" + canceledOrderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/payments")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("orderId", canceledOrderId))))
                .andExpect(status().isConflict());

        // Cancelamento via /payments/{id}/cancel em PACKING: USER -> 403, ADMIN -> 200 (REFUND_PENDING)
        String packingOrderId = checkoutTwoItems(customer, 2, 1);
        String packingPaymentId = createPayment(customer, packingOrderId);
        confirmPayment(customer, packingPaymentId, "pay-route-pack");

        // Estorno direto em pagamento PAID (sem cancelar antes) -> 409
        mockMvc.perform(post("/api/v1/admin/payments/" + packingPaymentId + "/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/v1/admin/orders/" + packingOrderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/payments/" + packingPaymentId + "/cancel")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/payments/" + packingPaymentId + "/cancel")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("CANCELED")))
                .andExpect(jsonPath("$.data.payment.status", is("REFUND_PENDING")));

        // Cancelamento via /payments/{id}/cancel em pedido já CANCELED -> 409
        mockMvc.perform(post("/api/v1/payments/" + packingPaymentId + "/cancel")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        // Estorno rejeitado quando pagamento está CANCELED -> 409
        String pendingOrderId = checkoutTwoItems(customer, 1, 1);
        String pendingPaymentId = createPayment(customer, pendingOrderId);
        mockMvc.perform(delete("/api/v1/orders/" + pendingOrderId)
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/payments/" + pendingPaymentId + "/refund")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isConflict());

        assertEquals(10, productRepository.findById(productA.id).orElseThrow().stock);
        assertEquals(5, productRepository.findById(productB.id).orElseThrow().stock);
    }
}
