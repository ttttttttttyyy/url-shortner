package com.url.shortly.identity.service;

import com.url.shortly.identity.support.AuthResult;

import com.url.shortly.identity.dto.LoginRequest;
import com.url.shortly.identity.dto.RegisterRequest;
import com.url.shortly.identity.dto.UserProfile;
import com.url.shortly.identity.support.ClientMetadata;

public interface AuthService {

    AuthResult register(RegisterRequest request, ClientMetadata metadata);

    AuthResult login(LoginRequest request, ClientMetadata metadata);

    AuthResult refresh(String rawRefreshToken, ClientMetadata metadata);

    void logout(String rawRefreshToken);

    UserProfile profile(Long userId);
}
