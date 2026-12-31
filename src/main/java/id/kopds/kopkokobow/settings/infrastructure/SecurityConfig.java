package id.kopds.kopkokobow.settings.infrastructure;

import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService;
import id.kopds.kopkokobow.ui.auth.LoginView;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@EnableWebSecurity
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationProvider authenticationProvider(
            DatabaseUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder,
            LoginAttemptGuard loginAttemptGuard,
            SingleDeviceSessionService sessionService
    ) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setPreAuthenticationChecks(user -> {
            if (loginAttemptGuard.isLocked(user.getUsername())) {
                throw new LockedException("Akun terkunci sementara karena terlalu banyak percobaan login gagal.");
            }
        });
        provider.setPostAuthenticationChecks(user -> sessionService.checkCanLogin(user.getUsername()));
        return provider;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            AuthenticationProvider authenticationProvider,
            LoginAttemptGuard loginAttemptGuard,
            SingleDeviceSessionService sessionService,
            AuditLogService auditLogService
    ) throws Exception {
        SavedRequestAwareAuthenticationSuccessHandler delegateSuccess = new SavedRequestAwareAuthenticationSuccessHandler();
        delegateSuccess.setDefaultTargetUrl("/");

        http.authenticationProvider(authenticationProvider);
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info", "/lisensi").permitAll()
        );
        http.with(VaadinSecurityConfigurer.vaadin(), configurer ->
                configurer.loginView(LoginView.class)
        );
        http.formLogin(form -> form
                .loginPage("/login")
                .successHandler((request, response, authentication) -> {
                    String username = authentication.getName();
                    loginAttemptGuard.recordSuccess(username);
                    String token = sessionService.registerLogin(username);
                    HttpSession session = request.getSession(true);
                    session.setAttribute(SingleDeviceSessionService.SESSION_TOKEN_ATTR, token);
                    delegateSuccess.onAuthenticationSuccess(request, response, authentication);
                })
                .failureHandler((request, response, exception) -> {
                    String username = request.getParameter("username");
                    if (exception instanceof ActiveOnAnotherDeviceException activeEx) {
                        String encodedDevice = URLEncoder.encode(activeEx.getActiveDeviceLabel(), StandardCharsets.UTF_8);
                        response.sendRedirect("/login?alreadyActive=true&device=" + encodedDevice);
                        return;
                    }
                    if (exception instanceof LockedException) {
                        response.sendRedirect("/login?locked=true");
                        return;
                    }
                    int count = loginAttemptGuard.recordFailure(username);
                    auditLogService.record(username, "LOGIN_FAILED", "SESSION", null,
                            "Login gagal (percobaan #" + count + ")");
                    if (loginAttemptGuard.isLocked(username)) {
                        response.sendRedirect("/login?locked=true");
                    } else {
                        response.sendRedirect("/login?error");
                    }
                })
                .permitAll()
        );
        http.logout(logout -> logout
                .addLogoutHandler((request, response, authentication) -> {
                    HttpSession session = request.getSession(false);
                    Object tok = session == null ? null
                            : session.getAttribute(SingleDeviceSessionService.SESSION_TOKEN_ATTR);
                    if (authentication != null && tok != null) {
                        sessionService.clearSessionIfMatching(authentication.getName(), String.valueOf(tok));
                    }
                })
        );
        return http.build();
    }
}
