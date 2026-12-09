package com.url.shortly.identity.service;

import com.url.shortly.identity.dto.ChangePasswordRequest;
import com.url.shortly.identity.dto.ConfirmEmailChangeRequest;
import com.url.shortly.identity.dto.LoginRequest;
import com.url.shortly.identity.dto.PasswordResetConfirmRequest;
import com.url.shortly.identity.dto.RegisterRequest;
import com.url.shortly.identity.dto.UpdateProfileRequest;
import com.url.shortly.identity.dto.UserProfile;
import com.url.shortly.identity.dto.VerifyEmailRequest;
import com.url.shortly.identity.support.AuthResult;
import com.url.shortly.identity.support.ClientMetadata;

public interface AuthService {

    /** Creates an unverified account, mails a code and returns the profile. */
    UserProfile register(RegisterRequest request, ClientMetadata metadata);

    AuthResult login(LoginRequest request, ClientMetadata metadata);

    AuthResult refresh(String rawRefreshToken, ClientMetadata metadata);

    void logout(String rawRefreshToken);

    UserProfile profile(Long userId);

    /**
     * Updates the display name; a blank email leaves the address unchanged and
     * a filled one starts the verified email-change flow.
     */
    UserProfile updateProfile(Long userId, UpdateProfileRequest request);

    /** Consumes a registration code, marks the address verified and signs in. */
    AuthResult verifyEmail(VerifyEmailRequest request, ClientMetadata metadata);

    /** Sends a fresh code to an unverified or pending address. */
    void resendVerificationCode(String email);

    /** Applies the pending address after its code has been confirmed. */
    UserProfile confirmEmailChange(Long userId, ConfirmEmailChangeRequest request);

    /** Changes the password and revokes every other refresh session. */
    void changePassword(Long userId, ChangePasswordRequest request, String rawRefreshToken);

    void requestPasswordReset(String email);

    void confirmPasswordReset(PasswordResetConfirmRequest request);

    void resendPasswordReset(String email);
}
