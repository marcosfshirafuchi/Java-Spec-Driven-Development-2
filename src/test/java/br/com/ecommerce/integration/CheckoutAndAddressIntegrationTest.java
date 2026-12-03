package br.com.ecommerce.integration;

import br.com.ecommerce.model.Category;
import br.com.ecommerce.model.OrderStatus;
import br.com.ecommerce.model.Product;
import br.com.ecommerce.model.ProductStatus;
import br.com.ecommerce.model.PurchaseOrder;
import br.com.ecommerce.model.Role;
import br.com.ecommerce.model.User;
import br.com.ecommerce.repository.ProductRepository;
import br.com.ecommerce.repository.PurchaseOrderRepository;
import br.com.ecommerce.service.CartService;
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
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CheckoutAndAddressIntegrationTest {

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
    private CartService cartService;

    private User customer;
    private Category category;
    private Product notebook;

    @BeforeEach
    void setup() {
        helper.cleanDatabase();
        customer = helper.createUser("Cliente 1", "cliente1@test.com", Role.USER);
        helper.clearCart(customer);
        category = helper.createCategory("Eletrônicos");
        notebook = helper.createProduct(category, "Notebook Pro", new BigDecimal("3500.00"), 10, ProductStatus.ACTIVE);
    }

    @Test
    void checkoutWithCompleteAddressCreatesPendingOrderReducesStockAndClearsCart() throws Exception {
        helper.addItemToCart(customer, notebook, 2);

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload("Sala 42"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status", is("PENDING")))
                .andExpect(jsonPath("$.data.totalValue", is(7000.00)))
                .andExpect(jsonPath("$.data.tenantId").doesNotExist())
                .andExpect(jsonPath("$.data.deliveryAddress.id", notNullValue()))
                .andExpect(jsonPath("$.data.deliveryAddress.recipientName", is("Maria Oliveira")))
                .andExpect(jsonPath("$.data.deliveryAddress.complement", is("Sala 42")))
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].quantity", is(2)));

        Product updated = productRepository.findById(notebook.id).orElseThrow();
        assertEquals(8, updated.stock);
        assertTrue(cartService.get(customer.id).items().isEmpty());
    }

    @Test
    void checkoutWithoutOptionalComplementSucceeds() throws Exception {
        helper.addItemToCart(customer, notebook, 1);

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status", is("PENDING")))
                .andExpect(jsonPath("$.data.deliveryAddress.complement", nullValue()));
    }

    @Test
    void checkoutWithMissingAddressOrMissingRequiredFieldFailsAtomicallyWithoutChangingStockOrCart() throws Exception {
        helper.addItemToCart(customer, notebook, 3);

        // Sem body
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        // Campo obrigatório ausente (zipCode)
        Map<String, Object> incompleteAddress = helper.validAddressMap(null);
        incompleteAddress.remove("zipCode");
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("deliveryAddress", incompleteAddress))))
                .andExpect(status().isBadRequest());

        Product unchanged = productRepository.findById(notebook.id).orElseThrow();
        assertEquals(10, unchanged.stock);
        assertEquals(1, cartService.get(customer.id).items().size());
        assertEquals(0, orderRepository.count());
    }

    @Test
    void customerListReturnsAllOwnOrdersWithoutRestrictivePaginationAndIncludesAddressAndItems() throws Exception {
        for (int i = 0; i < 3; i++) {
            helper.addItemToCart(customer, notebook, 1);
            mockMvc.perform(post("/api/v1/orders")
                            .header("Authorization", helper.bearerToken(customer))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(helper.validCheckoutPayload("Apto " + i))))
                    .andExpect(status().isCreated());
        }

        User otherUser = helper.createUser("Outro", "outro@test.com", Role.USER);
        helper.addItemToCart(otherUser, notebook, 1);
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(otherUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.pagination").doesNotExist())
                .andExpect(jsonPath("$.data[0].deliveryAddress.street", is("Avenida Paulista")))
                .andExpect(jsonPath("$.data[0].items", hasSize(1)));
    }

    @Test
    void deliveryAddressIsImmutableAfterOrderCreation() throws Exception {
        helper.addItemToCart(customer, notebook, 1);
        String body = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload("Original"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String orderId = objectMapper.readTree(body).path("data").path("id").asText();
        PurchaseOrder created = orderRepository.findWithDetailsById(orderId).orElseThrow();
        assertNotNull(created.deliveryAddress);
        assertEquals(OrderStatus.PENDING, created.status);

        // Tentativa de alteração via endpoint não existente / bloqueado mantém endereço imutável
        mockMvc.perform(put("/api/v1/orders/" + orderId + "/delivery-address")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validAddressMap("Alterado"))))
                .andExpect(status().is4xxClientError());

        PurchaseOrder reloaded = orderRepository.findWithDetailsById(orderId).orElseThrow();
        assertEquals("Original", reloaded.deliveryAddress.complement);
    }

    @Test
    void checkoutNormalizesBlankComplementRejectsBlankRequiredFieldAndRequiresAuth() throws Exception {
        helper.addItemToCart(customer, notebook, 2);

        // Sem autenticação -> 401
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload(null))))
                .andExpect(status().isUnauthorized());

        // Campo obrigatório em branco (street = "   ") -> 400 sem alterar estoque/carrinho
        Map<String, Object> blankStreet = helper.validAddressMap(null);
        blankStreet.put("street", "   ");
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("deliveryAddress", blankStreet))))
                .andExpect(status().isBadRequest());

        assertEquals(10, productRepository.findById(notebook.id).orElseThrow().stock);
        assertEquals(1, cartService.get(customer.id).items().size());

        // Complemento em branco -> normalizado para null e checkout concluído
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", helper.bearerToken(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(helper.validCheckoutPayload("   "))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.deliveryAddress.complement", nullValue()));

        assertEquals(8, productRepository.findById(notebook.id).orElseThrow().stock);
    }
}
