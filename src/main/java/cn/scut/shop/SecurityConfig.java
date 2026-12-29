package cn.scut.shop;

import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(JdbcClient db) {
        return username -> db.sql("SELECT username, password_hash, role, enabled FROM accounts WHERE username = ?")
                .param(username).query((row, index) -> User.withUsername(row.getString("username"))
                        .password(row.getString("password_hash")).roles(row.getString("role"))
                        .disabled(!row.getBoolean("enabled")).build())
                .optional().orElseThrow(() -> new UsernameNotFoundException(username));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountService accounts) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/products/**", "/login", "/register", "/assets/**", "/error").permitAll()
                        .requestMatchers("/sales/**").hasRole("SALES")
                        .requestMatchers("/cart/**", "/orders/**").hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                .formLogin(login -> login.loginPage("/login").defaultSuccessUrl("/", false).permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/"))
                .addFilterAfter(new EnabledAccountFilter(accounts),
                        org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
                .build();
    }

    @Bean
    ApplicationRunner demoAccounts(AccountService accounts, @Value("${shop.sales.username}") String sales,
                                   @Value("${shop.sales.password}") String salesPassword,
                                   @Value("${shop.demo.username}") String demo,
                                   @Value("${shop.demo.password}") String demoPassword) {
        return args -> {
            accounts.createDemo(sales, salesPassword, "SALES");
            accounts.createDemo(demo, demoPassword, "CUSTOMER");
        };
    }
}
