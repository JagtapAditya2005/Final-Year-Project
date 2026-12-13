package com.attendance.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final String allowedOrigins;
    private final boolean swaggerEnabled;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000}") String allowedOrigins,
            @Value("${app.security.swagger-enabled:true}") boolean swaggerEnabled) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.allowedOrigins = allowedOrigins;
        this.swaggerEnabled = swaggerEnabled;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setContentType("application/json");
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.getWriter().write("{\"success\":false,\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Authentication is required to access this resource\"}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setContentType("application/json");
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.getWriter().write("{\"success\":false,\"status\":403,\"error\":\"Forbidden\",\"message\":\"You do not have permission to access this resource\"}");
                })
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                // Public authentication and documentation endpoints
                .requestMatchers("/api/v1/auth/login", "/api/auth/login").permitAll()
                .requestMatchers("/api/v1/auth/forgot-password/**").permitAll()
                .requestMatchers("/api/auth/forgot-password", "/api/auth/verify-reset-otp", "/api/auth/reset-password").permitAll()
                .requestMatchers("/api/auth/first-login/**", "/api/v1/auth/first-login/**").authenticated()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                    .access((authCtx, ctx) -> new org.springframework.security.authorization.AuthorizationDecision(swaggerEnabled || authCtx.get().isAuthenticated()))
                .requestMatchers("/", "/health", "/api/v1/health", "/actuator/health").permitAll()

                // Authenticated user self profile & credentials
                .requestMatchers("/api/v1/auth/me").authenticated()
                .requestMatchers("/api/v1/auth/change-password").authenticated()

                // Staff self-service biometric status & re-enrollment
                .requestMatchers("/api/v1/staff/me/**").hasAnyRole("STAFF", "TEACHER", "ADMIN")

                // Attendance marking - staff, teacher, admin
                .requestMatchers(HttpMethod.POST, "/api/v1/attendance/mark").hasAnyRole("STAFF", "TEACHER", "ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/sessions/**").hasAnyRole("STAFF", "TEACHER", "ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/v1/attendance-sessions/active").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/attendance-sessions/*").authenticated()

                // Attendance Session Management - Admin and Teacher
                .requestMatchers(HttpMethod.POST, "/api/v1/attendance-sessions").hasAnyRole("ADMIN", "TEACHER")
                .requestMatchers(HttpMethod.PATCH, "/api/v1/attendance-sessions/*/close").hasAnyRole("ADMIN", "TEACHER")

                // Staff CRUD and Biometric Enrollment Management - Admin and Teacher
                .requestMatchers("/api/v1/staff/**").hasAnyRole("ADMIN", "TEACHER")

                // Organization, Policies, Leaves, On-Duty, Holidays, Corrections, Salary, Performance
                .requestMatchers(HttpMethod.GET, "/api/v1/departments/**", "/api/v1/designations/**", "/api/v1/policies/**", "/api/v1/holidays/**").authenticated()
                .requestMatchers("/api/v1/departments/**", "/api/v1/designations/**", "/api/v1/policies/**", "/api/v1/holidays/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/leaves/**", "/api/v1/on-duty/**", "/api/v1/attendance-corrections/**").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/salary/deductions/me").authenticated()
                .requestMatchers("/api/v1/salary/**").hasAnyRole("ADMIN", "TEACHER")
                .requestMatchers("/api/v1/performance/**").hasAnyRole("ADMIN", "TEACHER")

                // Attendance query and manual corrections
                .requestMatchers(HttpMethod.PATCH, "/api/v1/attendance/*/correct").hasAnyRole("ADMIN", "TEACHER")
                .requestMatchers(HttpMethod.GET, "/api/v1/attendance/**").hasAnyRole("ADMIN", "TEACHER", "STAFF")

                // Reports and Dashboard
                .requestMatchers("/api/v1/dashboard/**").hasAnyRole("ADMIN", "TEACHER", "STAFF")
                .requestMatchers("/api/v1/reports/**").hasAnyRole("ADMIN", "TEACHER", "STAFF")

                .anyRequest().authenticated()
            );

        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        Set<String> originPatterns = new LinkedHashSet<>();
        Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .map(s -> s.replaceAll("^[\"']+|[\"']+$", ""))
                .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
                .filter(s -> !s.isEmpty())
                .forEach(originPatterns::add);
        // Ensure deployed Vercel BioFence frontend is permitted even if Render CORS_ALLOWED_ORIGINS still defaults to localhost
        originPatterns.add("https://biofence-attendance-system.vercel.app");
        originPatterns.add("https://biofence-attendance-system-*.vercel.app");

        configuration.setAllowedOriginPatterns(new ArrayList<>(originPatterns));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization", "Content-Disposition"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
