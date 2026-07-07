package com.dmg.hkecom.auth;

import com.dmg.hkecom.auth.dto.AuthResponse;
import com.dmg.hkecom.auth.dto.LoginRequest;
import com.dmg.hkecom.auth.dto.RegisterRequest;

public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);
}
