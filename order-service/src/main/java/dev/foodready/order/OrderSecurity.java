package dev.foodready.order;

import dev.foodready.common.AccountPrincipal;
import jakarta.servlet.DispatcherType;
import java.util.UUID;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class OrderSecurity {
    @Bean
    SecurityFilterChain orderFilterChain(HttpSecurity http) throws Exception {
        return http
                .httpBasic(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(EndpointRequest.to("health", "metrics")).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/app.js", "/styles.css").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/me", "/api/orders", "/api/orders/*")
                            .hasAnyRole("CUSTOMER", "EMPLOYEE")
                        .requestMatchers(HttpMethod.GET, "/api/menu", "/api/notifications").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/orders").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.PATCH, "/api/orders/*/status").hasRole("EMPLOYEE")
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    UserDetailsService orderAccounts(JdbcClient jdbc) {
        return login -> jdbc.sql("SELECT id, login, password_hash, role FROM users WHERE login = :login")
                .param("login", login)
                .query((rs, row) -> new AccountPrincipal(
                        rs.getObject("id", UUID.class), rs.getString("login"),
                        rs.getString("password_hash"), rs.getString("role")))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    @Bean
    BCryptPasswordEncoder demoPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
