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
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderConcurrencyIntegrationTest {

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
    private User customer1;
    private User customer2;
    private Product scarceProduct;

    @BeforeEach
    void setup() {
        helper.cleanDatabase();
        admin = helper.createUser("Admin", "admin@conc.com", Role.ADMIN);
        customer1 = helper.createUser("C1", "c1@conc.com", Role.USER);
        customer2 = helper.createUser("C2", "c2@conc.com", Role.USER);
        helper.clearCart(customer1);
        helper.clearCart(customer2);
        Category category = helper.createCategory("Limitados");
        scarceProduct = helper.createProduct(category, "GPU Rara", new BigDecimal("5000.00"), 1, ProductStatus.ACTIVE);
    }

    @Test
    void concurrentCheckoutsForLastUnitAllowOnlyOneAndNeverLeaveNegativeStock() throws Exception {
        helper.addItemToCart(customer1, scarceProduct, 1);
        helper.addItemToCart(customer2, scarceProduct, 1);

        String payload = objectMapper.writeValueAsString(helper.validCheckoutPayload(null));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> task1 = () -> {
            ready.countDown();
            start.await();
            MvcResult res = mockMvc.perform(post("/api/v1/orders")
                            .header("Authorization", helper.bearerToken(customer1))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andReturn();
            return res.getResponse().getStatus();
        };

        Callable<Integer> task2 = () -> {
            ready.countDown();
            start.await();
            MvcResult res = mockMvc.perform(post("/api/v1/orders")
                            .header("Authorization", helper.bearerToken(customer2))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andReturn();
            return res.getResponse().getStatus();
        };

        Future<Integer> f1 = pool.submit(task1);
        Future<Integer> f2 = pool.submit(task2);
        ready.await();
        start.countDown();

        List<Integer> statuses = List.of(f1.get(), f2.get());
        pool.shutdown();

        long createdCount = statuses.stream().filter(s -> s == 201).count();
        long rejectedCount = statuses.stream().filter(s -> s == 409).count();

        assertEquals(1, createdCount);
        assertEquals(1, rejectedCount);
        assertEquals(0, productRepository.findById(scarceProduct.id).orElseThrow().stock);
        assertEquals(1, orderRepository.count());
    }

    @Test
    void concurrentCancellationsOfSameOrderRestoreStockAtMostOnce() throws Exception {
        helper.addItemToCart(customer1, scarceProduct, 1);
        String body = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderId = objectMapper.readTree(body).path("data").path("id").asText();

        assertEquals(0, productRepository.findById(scarceProduct.id).orElseThrow().stock);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> cancelTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(delete("/api/v1/orders/" + orderId)
                            .header("Authorization", helper.bearerToken(customer1)))
                    .andReturn().getResponse().getStatus();
        };

        Future<Integer> f1 = pool.submit(cancelTask);
        Future<Integer> f2 = pool.submit(cancelTask);
        ready.await();
        start.countDown();

        List<Integer> statuses = List.of(f1.get(), f2.get());
        pool.shutdown();

        assertEquals(1, statuses.stream().filter(s -> s == 200).count());
        assertTrue(statuses.stream().anyMatch(s -> s == 409));
        assertEquals(1, productRepository.findById(scarceProduct.id).orElseThrow().stock);
        assertEquals(OrderStatus.CANCELED, orderRepository.findById(orderId).orElseThrow().status);
    }

    @Test
    void concurrentPaymentConfirmationAndAdminCancellationMaintainConsistentStateWithoutDeadlock() throws Exception {
        helper.addItemToCart(customer1, scarceProduct, 1);
        String body = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderId = objectMapper.readTree(body).path("data").path("id").asText();

        String payBody = mockMvc.perform(post("/api/v1/payments")
                        .header("Authorization", helper.bearerToken(customer1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("orderId", orderId))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String paymentId = objectMapper.readTree(payBody).path("data").path("id").asText();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> confirmTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                            .header("Authorization", helper.bearerToken(customer1))
                            .header("Idempotency-Key", "race-confirm-1"))
                    .andReturn().getResponse().getStatus();
        };

        Callable<Integer> adminCancelTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(delete("/api/v1/orders/" + orderId)
                            .header("Authorization", helper.bearerToken(admin)))
                    .andReturn().getResponse().getStatus();
        };

        Future<Integer> confirmFuture = pool.submit(confirmTask);
        Future<Integer> cancelFuture = pool.submit(adminCancelTask);
        ready.await();
        start.countDown();

        int confirmStatus = confirmFuture.get();
        int cancelStatus = cancelFuture.get();
        pool.shutdown();

        assertTrue(confirmStatus == 200 || confirmStatus == 409,
                "Status inesperado na confirmação concorrente: " + confirmStatus);
        assertTrue(cancelStatus == 200 || cancelStatus == 409,
                "Status inesperado no cancelamento concorrente: " + cancelStatus);

        OrderStatus finalOrderStatus = orderRepository.findById(orderId).orElseThrow().status;
        PaymentStatus finalPaymentStatus = paymentRepository.findById(paymentId).orElseThrow().status;
        int finalStock = productRepository.findById(scarceProduct.id).orElseThrow().stock;

        if (cancelStatus == 200) {
            assertEquals(OrderStatus.CANCELED, finalOrderStatus);
            assertEquals(1, finalStock);
            assertTrue(finalPaymentStatus == PaymentStatus.CANCELED || finalPaymentStatus == PaymentStatus.REFUND_PENDING);
        } else {
            assertEquals(OrderStatus.PAID, finalOrderStatus);
            assertEquals(PaymentStatus.PAID, finalPaymentStatus);
            assertEquals(0, finalStock);
        }
    }

    @Test
    void concurrentPaymentCreationAndOrderCancellationNeverLeaveAwaitingPaymentOnCanceledOrder() throws Exception {
        helper.addItemToCart(customer1, scarceProduct, 1);
        String body = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderId = objectMapper.readTree(body).path("data").path("id").asText();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Integer> createPayTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(post("/api/v1/payments")
                            .header("Authorization", helper.bearerToken(customer1))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("orderId", orderId))))
                    .andReturn().getResponse().getStatus();
        };

        Callable<Integer> cancelTask = () -> {
            ready.countDown();
            start.await();
            return mockMvc.perform(delete("/api/v1/orders/" + orderId)
                            .header("Authorization", helper.bearerToken(customer1)))
                    .andReturn().getResponse().getStatus();
        };

        Future<Integer> createFuture = pool.submit(createPayTask);
        Future<Integer> cancelFuture = pool.submit(cancelTask);
        ready.await();
        start.countDown();

        int createStatus = createFuture.get();
        int cancelStatus = cancelFuture.get();
        pool.shutdown();

        assertTrue(createStatus == 201 || createStatus == 409,
                "Status inesperado na criação de pagamento concorrente: " + createStatus);
        assertTrue(cancelStatus == 200 || cancelStatus == 409,
                "Status inesperado no cancelamento concorrente: " + cancelStatus);

        OrderStatus finalOrderStatus = orderRepository.findById(orderId).orElseThrow().status;
        Optional<Payment> maybePayment = paymentRepository.findByOrderId(orderId);
        if (finalOrderStatus == OrderStatus.CANCELED) {
            assertEquals(1, productRepository.findById(scarceProduct.id).orElseThrow().stock);
            maybePayment.ifPresent(p -> assertEquals(PaymentStatus.CANCELED, p.status));
        }
    }
}
