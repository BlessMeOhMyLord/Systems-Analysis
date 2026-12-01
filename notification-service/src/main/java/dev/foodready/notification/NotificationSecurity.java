package dev.foodready.notification;

import dev.foodready.common.AccountPrincipal;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableConfigurationProperties(NotificationSecurity.DemoAccounts.class)
class NotificationSecurity {
    @Bean
    SecurityFilterChain notificationFilterChain(HttpSecurity http) throws Exception {
        return http
                .httpBasic(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(EndpointRequest.to("health", "metrics")).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/notifications").hasRole("CUSTOMER")
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    UserDetailsService notificationAccounts(DemoAccounts properties) {
        return login -> properties.accounts().stream().filter(account -> account.login().equals(login))
                .map(account -> new AccountPrincipal(account.id(), account.login(), account.passwordHash(), account.role()))
                .findFirst().orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
    }

    @Bean
    BCryptPasswordEncoder demoPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @ConfigurationProperties("foodready")
    record DemoAccounts(List<Account> accounts) {}

    record Account(UUID id, String login, String passwordHash, String role) {}
}
