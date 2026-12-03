package br.com.ecommerce.config;

import br.com.ecommerce.model.Role;
import br.com.ecommerce.model.User;
import br.com.ecommerce.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Inicializa uma conta ADMIN padrão em ambiente local para execução de testes funcionais (ex.: Postman)
 * sem expor endpoint público de criação de administradores.
 */
@Configuration
@ConditionalOnProperty(name = "app.admin-seed.enabled", havingValue = "true")
public class AdminSeedConfig {

    @Bean
    ApplicationRunner seedAdminUser(UserRepository users,
                                    PasswordEncoder passwordEncoder,
                                    @Value("${app.admin-seed.name:Administrador}") String name,
                                    @Value("${app.admin-seed.email:admin@ecommerce.local}") String email,
                                    @Value("${app.admin-seed.password:Admin@123}") String password) {
        return args -> users.findByEmail(email).orElseGet(() -> {
            User admin = new User();
            admin.name = name;
            admin.email = email;
            admin.password = passwordEncoder.encode(password);
            admin.role = Role.ADMIN;
            return users.save(admin);
        });
    }
}
