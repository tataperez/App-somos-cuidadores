package com.somoscuidadores.pv.system.infrastructure.rest;

import com.somoscuidadores.pv.system.application.port.input.GetSystemInfoUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System", description = "Información técnica y comprobación de conectividad")
public class SystemController {

    private final GetSystemInfoUseCase getSystemInfo;

    public SystemController(GetSystemInfoUseCase getSystemInfo) {
        this.getSystemInfo = getSystemInfo;
    }

    @GetMapping("/ping")
    @Operation(summary = "Comprueba que la API responde; devuelve versión y hora del negocio (Europe/Madrid)")
    public SystemInfoResponse ping() {
        return SystemInfoResponse.from(getSystemInfo.get());
    }
}
