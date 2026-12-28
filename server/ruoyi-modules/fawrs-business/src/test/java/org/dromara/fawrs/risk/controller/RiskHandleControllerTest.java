package org.dromara.fawrs.risk.controller;

import org.dromara.fawrs.risk.service.RiskAlertService;
import org.dromara.fawrs.risk.service.RiskConfigService;
import org.dromara.fawrs.risk.service.RiskQueryService;
import org.dromara.fawrs.risk.service.RiskRecipientService;
import org.dromara.fawrs.scope.UserScopeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@Tag("dev")
class RiskHandleControllerTest {

    @Mock private RiskConfigService configService;
    @Mock private RiskRecipientService recipientService;
    @Mock private RiskQueryService queryService;
    @Mock private RiskAlertService alertService;
    @Mock private UserScopeService userScopeService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        RiskController controller = new RiskController(configService, recipientService,
            queryService, alertService, userScopeService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void handleLinkServesMobilePageWithoutAdminLogin() throws Exception {
        mockMvc.perform(get("/fawrs/risk/handle/{token}", "raw-token")
                .accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("售后风险处理")));
    }

    @Test
    void publicDetailUsesTokenAndReturnsJson() throws Exception {
        when(queryService.publicDetail("raw-token")).thenReturn(Map.of("released", false));

        mockMvc.perform(get("/fawrs/risk/handle/{token}/detail", "raw-token")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.released").value(false));
    }

    @Test
    void publicReleaseAcceptsReasonAndAuditsRequest() throws Exception {
        mockMvc.perform(post("/fawrs/risk/handle/{token}", "raw-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"现场核实为正常退货\"}")
                .header("User-Agent", "Mobile UA"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(alertService).releaseByToken(eq("raw-token"), eq("现场核实为正常退货"),
            any(), eq("Mobile UA"), any());
    }
}
