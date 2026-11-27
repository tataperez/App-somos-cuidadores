package com.somoscuidadores.pv.identity.application.port.input;

import java.util.UUID;

public interface GetCurrentUserUseCase {

    UserView currentUser(UUID userId);
}
