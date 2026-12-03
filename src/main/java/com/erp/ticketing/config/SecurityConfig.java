package com.erp.ticketing.config;

import com.erp.ticketing.security.CorrelationIdFilter;
import com.erp.ticketing.security.HelpdeskPermission;
import com.erp.ticketing.security.JwtAuthenticationFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Every endpoint lives under {@code /api/helpdesk/**} and is reached through the
 * API gateway, which owns CORS - so CORS is off here, as in the platform's other
 * services. Roles are the helpdesk roles resolved by
 * {@link com.erp.ticketing.security.UserRoleResolver}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String BASE = "/api/helpdesk";
    private static final String[] STAFF = {"AGENT", "MANAGER", "ADMIN"};
    private static final String[] ALL_ROLES = {"REQUESTER", "AGENT", "MANAGER", "ADMIN"};

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final CorrelationIdFilter correlationIdFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, CorrelationIdFilter correlationIdFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.correlationIdFilter = correlationIdFilter;
    }

    private static String perm(String key) {
        return HelpdeskPermission.authority(key);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(correlationIdFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(jwtAuthenticationFilter, CorrelationIdFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Ticket Settings: each area has its own permission key (identity-service V52).
                        .requestMatchers(BASE + "/admin/identity-departments").hasAuthority(perm(HelpdeskPermission.SETTINGS_DEPARTMENTS))
                        .requestMatchers(BASE + "/admin/departments/**")
                        .hasAnyAuthority(perm(HelpdeskPermission.SETTINGS_DEPARTMENTS), perm(HelpdeskPermission.SETTINGS_TICKET_TYPES))
                        .requestMatchers(BASE + "/admin/ticket-types/**", BASE + "/admin/categories/**", BASE + "/admin/forms/**")
                        .hasAuthority(perm(HelpdeskPermission.SETTINGS_TICKET_TYPES))
                        .requestMatchers(BASE + "/admin/sla-calendars/**", BASE + "/admin/sla-policies/**")
                        .hasAuthority(perm(HelpdeskPermission.SETTINGS_SLA))
                        .requestMatchers(BASE + "/admin/notification-templates/**", BASE + "/admin/notification-recipients/**")
                        .hasAuthority(perm(HelpdeskPermission.SETTINGS_NOTIFICATIONS))
                        .requestMatchers(BASE + "/admin/routing-rules/**").hasAuthority(perm(HelpdeskPermission.SETTINGS_ROUTING))
                        // Everything else under /admin (audit, workflow, automation, approval policies,
                        // notification outbox) is not in the UI and stays with helpdesk admins.
                        .requestMatchers(BASE + "/admin/**").hasRole("ADMIN")

                        // Department reads feed the ticket form and assignment dropdowns; changes are settings.
                        .requestMatchers(HttpMethod.GET, BASE + "/departments/**").hasAnyRole(ALL_ROLES)
                        .requestMatchers(BASE + "/departments/**").hasAuthority(perm(HelpdeskPermission.SETTINGS_DEPARTMENTS))

                        // Everyone gets their own small dashboard summary; the dashboard and reports need the key.
                        .requestMatchers(HttpMethod.GET, BASE + "/reports/dashboard/summary").hasAnyRole(ALL_ROLES)
                        .requestMatchers(BASE + "/reports/**").hasAuthority(perm(HelpdeskPermission.DASHBOARD_VIEW))

                        .requestMatchers(HttpMethod.POST, BASE + "/tickets").hasAuthority(perm(HelpdeskPermission.TICKET_CREATE))
                        // Each ticket in a bulk action is still checked by TicketService.update.
                        .requestMatchers(HttpMethod.POST, BASE + "/tickets/bulk-action").hasAnyAuthority(
                                perm(HelpdeskPermission.TICKET_ASSIGN), perm(HelpdeskPermission.TICKET_REASSIGN),
                                perm(HelpdeskPermission.TICKET_ASSIGN_DEPARTMENT), perm(HelpdeskPermission.TICKET_STATUS))

                        // Problems, changes and major incidents are worked by staff; requesters only get the
                        // customer-facing view of active incidents.
                        .requestMatchers(HttpMethod.GET, BASE + "/major-incidents/public").hasAnyRole(ALL_ROLES)
                        .requestMatchers(BASE + "/problems/**", BASE + "/changes/**", BASE + "/major-incidents/**")
                        .hasAnyRole(STAFF)

                        .requestMatchers(BASE + "/**").hasAnyRole(ALL_ROLES)
                        .anyRequest().denyAll());

        return http.build();
    }

    /**
     * Both filters are {@code @Component}s, which Spring Boot would otherwise also
     * register as plain servlet filters outside the security chain. They run inside
     * the chain above instead, so authorization sees the authentication they set.
     */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilterRegistration(CorrelationIdFilter filter) {
        FilterRegistrationBean<CorrelationIdFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
