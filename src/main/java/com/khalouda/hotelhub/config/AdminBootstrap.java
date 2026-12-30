package com.khalouda.hotelhub.config;

import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.model.enums.UserRole;
import com.khalouda.hotelhub.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Creates the first admin account from ADMIN_EMAIL / ADMIN_PASSWORD.
 * Registration only ever creates GUEST users, so this is the one way an admin comes to exist.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${ticketing.admin.email:}")
    private String email;

    @Value("${ticketing.admin.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(email) || !StringUtils.hasText(password)) {
            return;
        }
        if (userRepository.findByEmail(email).isPresent()) {
            return;
        }
        userRepository.insert(User.builder()
                .firstName("Admin")
                .lastName("Admin")
                .email(email)
                .password(passwordEncoder.encode(password))
                .role(UserRole.ADMIN)
                .build());
        log.info("created admin account {}", email);
    }
}
