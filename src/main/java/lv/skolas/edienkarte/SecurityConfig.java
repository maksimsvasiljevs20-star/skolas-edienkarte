package lv.skolas.edienkarte;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper json) throws Exception {
        // Spring Security проверяет роль для каждого административного API-запроса.
        // CSRF-токен из HTTP-сеанса защищает операции изменения данных.
        http.authorizeHttpRequests(routes -> routes
                        .requestMatchers(HttpMethod.GET, "/api/menu", "/api/csrf", "/api/menu/{id}/photo").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/menu/{id}/photo").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/admin/login").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").denyAll()
                        .anyRequest().permitAll())
                .requestCache(RequestCacheConfigurer::disable)
                .formLogin(login -> login
                        .loginPage("/admin")
                        .loginProcessingUrl("/api/admin/login")
                        .successHandler((request, response, authentication) -> response.setStatus(204))
                        .failureHandler((request, response, error) -> writeError(response, json,
                                HttpStatus.UNAUTHORIZED, "Nepareizs lietotājvārds vai parole.")))
                .logout(logout -> logout
                        .logoutUrl("/api/admin/logout")
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> writeError(response, json,
                                HttpStatus.UNAUTHORIZED, "Lūdzu, piesakieties administratora panelī."))
                        .accessDeniedHandler((request, response, error) -> writeError(response, json,
                                HttpStatus.FORBIDDEN, "Piekļuve liegta vai sesija vairs nav derīga.")));
        return http.build();
    }

    private void writeError(HttpServletResponse response, ObjectMapper json, HttpStatus status, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), Map.of("message", message));
    }
}
