package com.foxtrot.messenger.services.interfaces;

import com.foxtrot.messenger.dto.request.AuthRequest;
import com.foxtrot.messenger.dto.request.ConfirmRegistrationRequest;
import com.foxtrot.messenger.dto.response.AuthResponse;
import com.foxtrot.messenger.dto.request.RegisterRequest;

public interface IAuthService {

    AuthResponse login(AuthRequest request);

    void startRegistration(RegisterRequest request);

    AuthResponse confirmRegistration(ConfirmRegistrationRequest request);
}
