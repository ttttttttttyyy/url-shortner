package com.url.shortly.identity;

import com.url.shortly.identity.LoginRequest;
import com.url.shortly.identity.RegisterRequest;
import com.url.shortly.identity.UserProfile;
import com.url.shortly.identity.ClientMetadata;

public interface AuthService {

    AuthResult register(RegisterRequest request, ClientMetadata metadata);

    AuthResult login(LoginRequest request, ClientMetadata metadata);

    AuthResult refresh(String rawRefreshToken, ClientMetadata metadata);

    void logout(String rawRefreshToken);

    UserProfile profile(Long userId);
}
