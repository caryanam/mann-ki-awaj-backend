package com.mka.service.impl;

import com.mka.config.JwtService;
import com.mka.dto.request.*;
import com.mka.dto.response.AuthResponse;
import com.mka.dto.response.ProfileResponse;
import com.mka.entity.Admin;
import com.mka.entity.EmailVerification;
import com.mka.entity.MobileVerification;
import com.mka.entity.Profile;
import com.mka.entity.User;
import com.mka.enums.Role;
import com.mka.exception.ResourceAlreadyExistsException;
import com.mka.exception.ResourceNotFoundException;
import com.mka.exception.UnauthorizedException;
import com.mka.exception.ValidationException;
import com.mka.mapper.ProfileMapper;
import com.mka.repository.AdminRepository;
import com.mka.repository.EmailVerificationRepository;
import com.mka.repository.MobileVerificationRepository;
import com.mka.repository.ProfileRepository;
import com.mka.repository.UserRepository;
import com.mka.service.AuthService;
import com.mka.service.EmailVerificationService;
import com.mka.service.MobileVerificationService;
import com.mka.util.PhoneNumberUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import com.mka.entity.PendingRegistration;
import com.mka.repository.PendingRegistrationRepository;
import com.mka.service.EmailService;
import java.security.SecureRandom;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthServiceImpl.class);

    private final com.github.benmanes.caffeine.cache.Cache<String, java.util.concurrent.atomic.AtomicInteger> failedLoginAttempts =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(50_000)
                    .expireAfterWrite(15, java.util.concurrent.TimeUnit.MINUTES)
                    .build();

    private final com.github.benmanes.caffeine.cache.Cache<String, java.util.concurrent.atomic.AtomicInteger> forgotPasswordOtpAttempts =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
                    .maximumSize(50_000)
                    .expireAfterWrite(15, java.util.concurrent.TimeUnit.MINUTES)
                    .build();

    private void applyProgressiveDelay(String identifier) {
        if (identifier == null) return;
        int failures = failedLoginAttempts.get(identifier.toLowerCase(), k -> new java.util.concurrent.atomic.AtomicInteger(0)).incrementAndGet();
        long delayMs = switch (failures) {
            case 1 -> 100L;
            case 2 -> 500L;
            case 3 -> 1000L;
            default -> 2000L;
        };
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void recordFailedForgotPasswordOtp(String identifier, User user) {
        int attempts = forgotPasswordOtpAttempts.get(identifier.toLowerCase(), k -> new java.util.concurrent.atomic.AtomicInteger(0)).incrementAndGet();
        if (attempts >= 5) {
            if (user != null) {
                emailVerificationRepository.deleteByUser(user);
                mobileVerificationRepository.deleteByUser(user);
            }
            forgotPasswordOtpAttempts.invalidate(identifier.toLowerCase());
            throw new ValidationException("Too many failed attempts. This OTP has been invalidated. Please request a new one.");
        }
        throw new ValidationException("Invalid or expired OTP code. " + (5 - attempts) + " attempt(s) remaining.");
    }

    private final UserRepository userRepository;
    private final AdminRepository adminRepository;
    private final ProfileRepository profileRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final MobileVerificationRepository mobileVerificationRepository;
    private final PendingRegistrationRepository pendingRegistrationRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final MobileVerificationService mobileVerificationService;
    private final EmailService emailService;
    private final ProfileMapper profileMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.mka.service.security.RateLimiterService rateLimiterService;

    @Override
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        String rawMobile = request.getMobileNumber();
        String mobile = PhoneNumberUtil.normalizeMobile(rawMobile);

        if (mobile == null) {
            throw new ValidationException("Please enter a valid 10-digit Indian mobile number");
        }

        // 1. Check if user already exists in permanent users table
        Optional<User> existingUserOpt = userRepository.findByEmail(email);
        if (existingUserOpt.isPresent()) {
            User existingUser = existingUserOpt.get();
            if (Boolean.TRUE.equals(existingUser.getEmailVerified())) {
                throw new ResourceAlreadyExistsException("Email is already registered by a verified account");
            }
            // Delete old unverified user record so clean pending registration flow is used
            emailVerificationRepository.deleteByUser(existingUser);
            mobileVerificationRepository.deleteByUser(existingUser);
            userRepository.delete(existingUser);
            userRepository.flush();
        }

        // 2. Check if normalized mobile number is used by another user
        Optional<User> userWithMobileOpt = userRepository.findByMobileNumber(mobile);
        if (userWithMobileOpt.isPresent()) {
            User userWithMobile = userWithMobileOpt.get();
            if (Boolean.TRUE.equals(userWithMobile.getEmailVerified()) || Boolean.TRUE.equals(userWithMobile.getMobileVerified())) {
                throw new ResourceAlreadyExistsException("Mobile number is already registered by a verified account");
            }
            // Delete stale unverified record
            emailVerificationRepository.deleteByUser(userWithMobile);
            mobileVerificationRepository.deleteByUser(userWithMobile);
            userRepository.delete(userWithMobile);
            userRepository.flush();
        }

        // Generate 6-digit OTP code
        String otp = String.format("%06d", secureRandom.nextInt(1000000));
        LocalDateTime expiry = LocalDateTime.now().plusMinutes(15);

        // Find existing pending registration by email or update it cleanly (No SQL duplicate key errors)
        Optional<PendingRegistration> existingPendingOpt = pendingRegistrationRepository.findByEmail(email);
        PendingRegistration pending;
        if (existingPendingOpt.isPresent()) {
            pending = existingPendingOpt.get();
            pending.setFullName(request.getFullName().trim());
            pending.setMobileNumber(mobile);
            pending.setPassword(passwordEncoder.encode(request.getPassword()));
            pending.setOtp(otp);
            pending.setExpiryTime(expiry);
        } else {
            // Check if mobile number exists in another pending registration record
            Optional<PendingRegistration> pendingMobileOpt = pendingRegistrationRepository.findByMobileNumber(mobile);
            if (pendingMobileOpt.isPresent()) {
                pendingRegistrationRepository.delete(pendingMobileOpt.get());
                pendingRegistrationRepository.flush();
            }

            pending = PendingRegistration.builder()
                    .fullName(request.getFullName().trim())
                    .email(email)
                    .mobileNumber(mobile)
                    .password(passwordEncoder.encode(request.getPassword()))
                    .otp(otp)
                    .expiryTime(expiry)
                    .build();
        }

        pendingRegistrationRepository.save(pending);

        // Send OTP email
        try {
            emailService.sendEmail(
                    email,
                    "Mann Ki Aavaj - Registration Verification OTP",
                    "Your registration verification OTP code is: " + otp + ". Valid for 15 minutes."
            );
        } catch (Exception e) {}

        // DO NOT save to permanent 'users' database table until OTP is verified!
        return AuthResponse.builder()
                .email(email)
                .fullName(request.getFullName().trim())
                .emailVerified(false)
                .mobileVerified(false)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        final String input = request.getLoginIdentifier() != null ? request.getLoginIdentifier().trim() : "";
        if (input.isEmpty()) {
            throw new ValidationException("Email or mobile number is required");
        }

        if (rateLimiterService != null) {
            com.mka.service.security.RateLimitResult acctLimit =
                    rateLimiterService.tryConsume("login-account:" + input.toLowerCase(), 5, java.time.Duration.ofMinutes(1));
            if (!acctLimit.isAllowed()) {
                throw new com.mka.exception.RateLimitExceededException(
                        "Too many login attempts for this account. Please wait " + acctLimit.getRetryAfterSeconds() + " seconds.",
                        acctLimit.getRetryAfterSeconds()
                );
            }
        }
        String normalizedMobile = PhoneNumberUtil.normalizeMobile(input);
        boolean isEmail = PhoneNumberUtil.isEmail(input);

        // 1. Check Admin repository first (support both Email & Mobile Number)
        Optional<Admin> adminOpt = Optional.empty();
        if (isEmail) {
            adminOpt = adminRepository.findByEmail(input.toLowerCase());
        } else if (normalizedMobile != null) {
            adminOpt = adminRepository.findByMobileNumber(normalizedMobile);
        } else {
            adminOpt = adminRepository.findByEmail(input.toLowerCase())
                    .or(() -> adminRepository.findByMobileNumber(input));
        }

        if (adminOpt.isPresent()) {
            Admin admin = adminOpt.get();
            if (!admin.getActive() || admin.getDeleted()) {
                applyProgressiveDelay(input);
                throw new UnauthorizedException("Admin account is deactivated or deleted");
            }
            try {
                authenticateCredentials(admin.getEmail(), request.getPassword());
            } catch (BadCredentialsException ex) {
                applyProgressiveDelay(input);
                throw ex;
            }
            failedLoginAttempts.invalidate(input.toLowerCase());
            String token = jwtService.generateToken(admin.getEmail(), admin.getRole().name());

            return AuthResponse.builder()
                    .token(token)
                    .tokenType("Bearer")
                    .userId(admin.getId())
                    .email(admin.getEmail())
                    .fullName(admin.getFullName())
                    .role(admin.getRole())
                    .emailVerified(true)
                    .mobileVerified(true)
                    .build();
        }

        // 2. Check Standard User repository (support both Email & Mobile Number)
        Optional<User> userOpt = Optional.empty();
        if (isEmail) {
            userOpt = userRepository.findByEmail(input.toLowerCase());
        } else if (normalizedMobile != null) {
            userOpt = userRepository.findByMobileNumber(normalizedMobile);
        }

        // Fallback search if not matched by strict classification
        if (userOpt.isEmpty()) {
            userOpt = userRepository.findByEmail(input.toLowerCase())
                    .or(() -> userRepository.findByMobileNumber(input));
        }

        if (userOpt.isEmpty()) {
            applyProgressiveDelay(input);
            throw new BadCredentialsException("Invalid email/mobile or password");
        }

        User user = userOpt.get();

        if (!user.getActive() || user.getDeleted()) {
            applyProgressiveDelay(input);
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        try {
            authenticateCredentials(user.getEmail(), request.getPassword());
        } catch (BadCredentialsException ex) {
            applyProgressiveDelay(input);
            throw ex;
        }

        failedLoginAttempts.invalidate(input.toLowerCase());

        if (!Boolean.TRUE.equals(user.getEmailVerified()) && !Boolean.TRUE.equals(user.getMobileVerified())) {
            throw new UnauthorizedException("Please verify your email or mobile OTP before logging in.");
        }

        String token = jwtService.generateToken(user.getEmail(), user.getRole().name());
        Optional<Profile> profileOpt = profileRepository.findByUser(user);
        ProfileResponse profileResponse = profileOpt.map(profileMapper::toResponse).orElse(null);

        return AuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .userId(user.getId())
                .email(user.getEmail())
                .fullName(user.getFullName())
                .role(user.getRole())
                .emailVerified(user.getEmailVerified())
                .mobileVerified(user.getMobileVerified())
                .profile(profileResponse)
                .build();
    }

    private User findUserByIdentifier(String input) {
        if (input == null || input.trim().isEmpty()) {
            return null;
        }
        String trimmed = input.trim();
        String normalizedMobile = PhoneNumberUtil.normalizeMobile(trimmed);
        if (PhoneNumberUtil.isEmail(trimmed)) {
            return userRepository.findByEmail(trimmed.toLowerCase()).orElse(null);
        }
        if (normalizedMobile != null) {
            Optional<User> byMobile = userRepository.findByMobileNumber(normalizedMobile);
            if (byMobile.isPresent()) {
                return byMobile.get();
            }
        }
        return userRepository.findByEmail(trimmed.toLowerCase())
                .orElseGet(() -> userRepository.findByMobileNumber(trimmed).orElse(null));
    }

    @Override
    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        String input = request.getIdentifier() != null ? request.getIdentifier().trim() : "";
        User user = findUserByIdentifier(input);

        if (user == null) {
            log.info("Forgot password requested for non-existent identifier: {}", input);
            return; // Anti-enumeration: return silently with 200 OK
        }

        // Dispatch OTP via Email or Mobile SMS
        if (input.contains("@")) {
            emailVerificationService.sendVerificationOtp(user);
        } else {
            mobileVerificationService.sendOtp(user);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void verifyForgotPasswordOtp(VerifyForgotPasswordOtpRequest request) {
        String input = request.getIdentifier() != null ? request.getIdentifier().trim() : "";
        User user = findUserByIdentifier(input);

        if (user == null) {
            recordFailedForgotPasswordOtp(input, null);
            return;
        }

        if (input.contains("@")) {
            EmailVerification verification = emailVerificationRepository.findByUserAndOtpAndUsedFalse(user, request.getOtp().trim())
                    .orElse(null);
            if (verification == null || verification.isExpired()) {
                recordFailedForgotPasswordOtp(input, user);
                return;
            }
        } else {
            MobileVerification verification = mobileVerificationRepository.findByUserAndOtpAndUsedFalse(user, request.getOtp().trim())
                    .orElse(null);
            if (verification == null || verification.isExpired()) {
                recordFailedForgotPasswordOtp(input, user);
                return;
            }
        }
        forgotPasswordOtpAttempts.invalidate(input.toLowerCase());
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String input = request.getIdentifier() != null ? request.getIdentifier().trim() : "";
        User user = findUserByIdentifier(input);

        if (user == null) {
            throw new ResourceNotFoundException("Account not found");
        }

        // 1. Verify and consume the OTP
        if (input.contains("@")) {
            emailVerificationService.verifyEmail(new VerifyEmailRequest(user.getEmail(), request.getOtp()));
        } else {
            mobileVerificationService.verifyOtp(new VerifyMobileRequest(user.getMobileNumber(), request.getOtp()));
        }

        // 2. Update password securely
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
    }

    @Override
    @Transactional
    public void deleteAccount(DeleteAccountRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        if (!user.getActive() || user.getDeleted()) {
            throw new UnauthorizedException("User account is inactive or deleted");
        }

        authenticateCredentials(user.getEmail(), request.getPassword());
        user.setActive(false);
        user.setDeleted(true);
        userRepository.save(user);
    }

    private void authenticateCredentials(String email, String password) {
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, password));
        } catch (Exception ex) {
            throw new BadCredentialsException("Invalid email/mobile or password");
        }
    }
}
