package com.khalouda.hotelhub.service.impl;

import com.khalouda.hotelhub.model.dto.AuthenticationResponseDTO;
import com.khalouda.hotelhub.model.dto.LoginRequestDTO;
import com.khalouda.hotelhub.model.dto.RegistrationRequestDTO;
import com.khalouda.hotelhub.model.entity.Token;
import com.khalouda.hotelhub.model.entity.User;
import com.khalouda.hotelhub.model.enums.TokenType;
import com.khalouda.hotelhub.model.enums.UserRole;
import com.khalouda.hotelhub.repository.TokenRepository;
import com.khalouda.hotelhub.repository.UserRepository;
import com.khalouda.hotelhub.service.AuthenticationService;
import com.khalouda.hotelhub.util.JwtTokenUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthenticationServiceImpl implements AuthenticationService {

    private final UserRepository userRepository;
    private final TokenRepository tokenRepository;
    private final JwtTokenUtil jwtService;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;

    @Override
    public AuthenticationResponseDTO register(RegistrationRequestDTO input) {
        User user = User.builder()
                .firstName(input.getFirstName())
                .lastName(input.getLastName())
                .email(input.getEmail())
                .password(passwordEncoder.encode(input.getPassword()))
                .city(input.getCity())
                // Self-registration never grants privileges; admins are provisioned by AdminBootstrap.
                .role(UserRole.GUEST)
                .build();
        userRepository.insert(user);

        String jwtToken = jwtService.generateToken(user);
        saveUserToken(user, jwtToken);
        return AuthenticationResponseDTO.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .token(jwtToken)
                .role(user.getRole())
                .build();
    }

    @Override
    public AuthenticationResponseDTO login(LoginRequestDTO input) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(input.getEmail(), input.getPassword())
        );
        User user = userRepository.findByEmail(input.getEmail())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        String jwtToken = jwtService.generateToken(user);
        revokeAllUserTokens(user);
        saveUserToken(user, jwtToken);
        return AuthenticationResponseDTO.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .token(jwtToken)
                .role(user.getRole())
                .build();
    }

    @Override
    public void logout(HttpServletRequest request) {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            final String token = authHeader.substring(7);
            userRepository.findByEmail(jwtService.extractUsername(token))
                    .ifPresent(this::revokeAllUserTokens);
        }
    }

    private void saveUserToken(User user, String jwtToken) {
        Token token = Token.builder()
                .userId(user.getId())
                .token(jwtToken)
                .tokenType(TokenType.BEARER)
                .expired(false)
                .revoked(false)
                .build();
        tokenRepository.insert(token);
    }

    private void revokeAllUserTokens(User user) {
        var validUserTokens = tokenRepository.findAllValidTokensByUserId(user.getId());
        if (validUserTokens.isEmpty()) {
            return;
        }
        for (Token token : validUserTokens) {
            token.setExpired(true);
            token.setRevoked(true);
            tokenRepository.updateById(token);
        }
    }
}
