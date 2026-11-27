package com.somoscuidadores.pv.system.infrastructure.rest;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.somoscuidadores.pv.identity.infrastructure.security.JwtConfig;
import com.somoscuidadores.pv.identity.infrastructure.security.SecurityConfig;
import com.somoscuidadores.pv.system.application.port.input.GetSystemInfoUseCase;
import com.somoscuidadores.pv.system.domain.model.SystemInfo;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SystemController.class)
@Import({SecurityConfig.class, JwtConfig.class})
@ActiveProfiles("test")
class SystemControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GetSystemInfoUseCase getSystemInfo;

    @Test
    void pingIsPublicAndReturnsBusinessTimezone() throws Exception {
        when(getSystemInfo.get()).thenReturn(new SystemInfo(
            "somos-cuidadores-pv", "0.1.0", "Europe/Madrid",
            OffsetDateTime.parse("2026-07-01T12:00:00+02:00")));

        mvc.perform(get("/api/v1/system/ping"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.application").value("somos-cuidadores-pv"))
            .andExpect(jsonPath("$.timezone").value("Europe/Madrid"));
    }

    @Test
    void anyOtherApiEndpointRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/workers")).andExpect(status().isUnauthorized());
    }
}
