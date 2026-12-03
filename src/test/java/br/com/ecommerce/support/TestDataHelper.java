package br.com.ecommerce.support;

import br.com.ecommerce.model.Category;
import br.com.ecommerce.model.Product;
import br.com.ecommerce.model.ProductStatus;
import br.com.ecommerce.model.Role;
import br.com.ecommerce.model.User;
import br.com.ecommerce.repository.CategoryRepository;
import br.com.ecommerce.repository.PaymentRepository;
import br.com.ecommerce.repository.ProductRepository;
import br.com.ecommerce.repository.PurchaseOrderRepository;
import br.com.ecommerce.repository.UserRepository;
import br.com.ecommerce.service.CartService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Component
public class TestDataHelper {
    private final UserRepository users;
    private final CategoryRepository categories;
    private final ProductRepository products;
    private final PurchaseOrderRepository orders;
    private final PaymentRepository payments;
    private final CartService carts;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;

    public TestDataHelper(UserRepository users,
                          CategoryRepository categories,
                          ProductRepository products,
                          PurchaseOrderRepository orders,
                          PaymentRepository payments,
                          CartService carts,
                          PasswordEncoder passwordEncoder,
                          JwtEncoder jwtEncoder) {
        this.users = users;
        this.categories = categories;
        this.products = products;
        this.orders = orders;
        this.payments = payments;
        this.carts = carts;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
    }

    public void cleanDatabase() {
        payments.deleteAll();
        orders.deleteAll();
        products.deleteAll();
        categories.deleteAll();
        users.deleteAll();
    }

    public User createUser(String name, String email, Role role) {
        User u = new User();
        u.name = name;
        u.email = email;
        u.password = passwordEncoder.encode("Secret@123");
        u.role = role;
        return users.save(u);
    }

    public String bearerToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("ecommerce-springboot")
                .subject(user.id)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim("role", user.role.name())
                .claim("type", "access")
                .build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return "Bearer " + token;
    }

    public Category createCategory(String name) {
        Category c = new Category();
        c.name = name;
        return categories.save(c);
    }

    public Product createProduct(Category category, String name, BigDecimal price, int stock, ProductStatus status) {
        Product p = new Product();
        p.name = name;
        p.description = "Descrição de " + name;
        p.sku = "SKU-" + UUID.randomUUID().toString().substring(0, 8);
        p.price = price;
        p.stock = stock;
        p.status = status;
        p.category = category;
        return products.save(p);
    }

    public void addItemToCart(User user, Product product, int quantity) {
        carts.add(user.id, new CartService.AddItem(product.id, quantity));
    }

    public void clearCart(User user) {
        carts.clear(user.id);
    }

    public Map<String, Object> validAddressMap(String complement) {
        Map<String, Object> addr = new LinkedHashMap<>();
        addr.put("recipientName", "Maria Oliveira");
        addr.put("zipCode", "01310-100");
        addr.put("street", "Avenida Paulista");
        addr.put("number", "1000");
        if (complement != null) {
            addr.put("complement", complement);
        }
        addr.put("neighborhood", "Bela Vista");
        addr.put("city", "São Paulo");
        addr.put("state", "SP");
        addr.put("country", "Brasil");
        return addr;
    }

    public Map<String, Object> validCheckoutPayload(String complement) {
        return Map.of("deliveryAddress", validAddressMap(complement));
    }
}
