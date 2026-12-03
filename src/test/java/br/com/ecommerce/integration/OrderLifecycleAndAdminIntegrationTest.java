package br.com.ecommerce.integration;

import br.com.ecommerce.model.Category;
import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Product;
import br.com.ecommerce.model.ProductStatus;
import br.com.ecommerce.model.Role;
import br.com.ecommerce.model.User;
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
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderLifecycleAndAdminIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TestDataHelper helper;
    @Autowired
    private PurchaseOrderRepository orderRepository;

    private User admin;
    private User customerA;
    private User customerB;
    private Product product;

    @BeforeEach
    void setup() {
        helper.cleanDatabase();
        admin = helper.createUser("Admin", "admin@test.com", Role.ADMIN);
        customerA = helper.createUser("Cliente A", "a@test.com", Role.USER);
        customerB = helper.createUser("Cliente B", "b@test.com", Role.USER);
        helper.clearCart(customerA);
        helper.clearCart(customerB);
        Category category = helper.createCategory("Livros");
        product = helper.createProduct(category, "Clean Architecture", new BigDecimal("120.00"), 20, ProductStatus.ACTIVE);
    }

    private String createOrderFor(User user) throws Exception {
        helper.addItemToCart(user, product, 1);
        String json = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).path("data").path("id").asText();
    }

    private String createAndConfirmPayment(User user, String orderId, String key) throws Exception {
        String payJson = mockMvc.perform(post("/api/v1/payments")
                        .header("Authorization", helper.bearerToken(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("orderId", orderId))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String paymentId = objectMapper.readTree(payJson).path("data").path("id").asText();

        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                        .header("Authorization", helper.bearerToken(user))
                        .header("Idempotency-Key", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("PAID")))
                .andExpect(jsonPath("$.data.orderStatus", is("PAID")));
        return paymentId;
    }

    @Test
    void endToEndOrderLifecycleRespectsRolePermissions() throws Exception {
        String orderId = createOrderFor(customerA);
        String paymentId = createAndConfirmPayment(customerA, orderId, "key-e2e-1");

        // Confirmação repetida de pagamento é idempotente
        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/confirm")
                        .header("Authorization", helper.bearerToken(customerA))
                        .header("Idempotency-Key", "key-e2e-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("PAID")));

        // USER não pode acessar endpoints administrativos nem avançar para PACKING
        mockMvc.perform(get("/api/v1/admin/orders")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(customerA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isForbidden());

        // ADMIN avança PAID -> PACKING -> SHIPPED
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("PACKING")));

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SHIPPED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("SHIPPED")));

        // ADMIN não pode marcar DELIVERED
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isForbidden());

        // Outro cliente não pode marcar DELIVERED
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerB)))
                .andExpect(status().isForbidden());

        // Cliente titular marca DELIVERED
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status", is("DELIVERED")));

        assertEquals(OrderStatus.DELIVERED, orderRepository.findById(orderId).orElseThrow().status);
    }

    @Test
    void adminEndpointsSupportFilteringByCustomerAndStatusPaginationSortingAndDetailById() throws Exception {
        String orderA1 = createOrderFor(customerA);
        String orderA2 = createOrderFor(customerA);
        createAndConfirmPayment(customerA, orderA2, "key-a2");
        String orderB1 = createOrderFor(customerB);
        createAndConfirmPayment(customerB, orderB1, "key-b1");

        // Filtro combinado userId + status
        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("userId", customerA.id)
                        .param("status", "PAID")
                        .param("page", "1")
                        .param("limit", "10")
                        .param("sortBy", "createdAt")
                        .param("sortDir", "desc")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id", is(orderA2)))
                .andExpect(jsonPath("$.pagination.totalItems", is(1)));

        // Paginação com limite seguro (limit=2 sobre 3 pedidos)
        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("page", "1")
                        .param("limit", "2")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.pagination.totalItems", is(3)))
                .andExpect(jsonPath("$.pagination.totalPages", is(2)));

        // Consulta por ID
        mockMvc.perform(get("/api/v1/admin/orders/" + orderA1)
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id", is(orderA1)))
                .andExpect(jsonPath("$.data.deliveryAddress.city", is("São Paulo")));

        // Parâmetros fora dos limites e ordenação inválida aplicam fallback seguro
        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("page", "0")
                        .param("limit", "500")
                        .param("sortBy", "invalidField")
                        .param("sortDir", "asc")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.page", is(1)))
                .andExpect(jsonPath("$.pagination.limit", is(100)))
                .andExpect(jsonPath("$.data", hasSize(3)));

        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("page", "-1")
                        .param("limit", "0")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.page", is(1)))
                .andExpect(jsonPath("$.pagination.limit", is(1)))
                .andExpect(jsonPath("$.data", hasSize(1)));

        // Consulta admin por ID inexistente -> 404 e acesso USER -> 403
        mockMvc.perform(get("/api/v1/admin/orders/id-inexistente")
                        .header("Authorization", helper.bearerToken(admin)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/admin/orders/" + orderA1)
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidTransitionsAndOutOfOrderDeliveryAreRejected() throws Exception {
        String orderId = createOrderFor(customerA);

        // Cliente não pode entregar pedido PENDING nem inexistente
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/orders/id-inexistente/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isNotFound());

        // ADMIN não pode pular de PENDING para PACKING ou SHIPPED nem enviar status inválido/nulo
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/admin/orders/id-inexistente/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isNotFound());

        createAndConfirmPayment(customerA, orderId, "key-inv-1");

        // Cliente não pode entregar em PAID
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isConflict());

        // ADMIN não pode pular PAID -> SHIPPED nem usar PATCH status para CANCELED/PAID/PENDING/DELIVERED
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SHIPPED"))))
                .andExpect(status().isConflict());

        for (String disallowedTarget : new String[]{"CANCELED", "PAID", "PENDING"}) {
            mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                            .header("Authorization", helper.bearerToken(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("status", disallowedTarget))))
                    .andExpect(status().isConflict());
        }

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DELIVERED"))))
                .andExpect(status().isBadRequest());

        // Avança para PACKING: cliente ainda não pode entregar
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isConflict());

        // Avança para SHIPPED e tenta retroceder para PACKING
        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SHIPPED"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PACKING"))))
                .andExpect(status().isConflict());

        // Conclui entrega e rejeita nova tentativa de DELIVERED ou retrocesso pelo ADMIN
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/deliver")
                        .header("Authorization", helper.bearerToken(customerA)))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/v1/admin/orders/" + orderId + "/status")
                        .header("Authorization", helper.bearerToken(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "SHIPPED"))))
                .andExpect(status().isConflict());
    }
}
