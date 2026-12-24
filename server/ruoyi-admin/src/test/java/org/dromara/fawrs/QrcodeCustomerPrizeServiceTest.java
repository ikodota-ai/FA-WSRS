package org.dromara.fawrs;

import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper;
import org.dromara.fawrs.qrcode.dto.CustomerPrizeView;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerPrizeService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerService;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerSessionService;
import org.dromara.fawrs.qrcode.service.QrcodeClaimTicketService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeCustomerPrizeServiceTest {

    private static final String TENANT_A = "100001";

    @Autowired
    private QrcodeCustomerPrizeService prizeService;
    @Autowired
    private QrcodeCustomerService customerService;
    @Autowired
    private QrcodeUniqueCodeMapper codeMapper;
    @Autowired
    private QrcodeCustomerSessionService sessionService;
    @Autowired
    private QrcodeClaimTicketService claimTicketService;
    @Autowired
    private MockMvc mockMvc;

    @Test
    void listsOnlyCustomerCodesAndHidesOtherPersonsClaimAmount() {
        QrcodeWeworkCustomer customer = customerService.ensureCustomer(
            TENANT_A, "wm-prize-owner", "staff", "ADD_EVENT");
        QrcodeWeworkCustomer other = customerService.ensureCustomer(
            TENANT_A, "wm-prize-other", "staff", "ADD_EVENT");

        QrcodeUniqueCode claimed = code("SYPRIZEOWNER001", QrcodeUniqueCode.STATUS_CLAIMED);
        QrcodeUniqueCode reported = code("SYPRIZEOWNER002", QrcodeUniqueCode.STATUS_REPORTED);
        QrcodeUniqueCode otherCode = code("SYPRIZEOTHER001", QrcodeUniqueCode.STATUS_CLAIMED);
        QrcodeUniqueCode returned = code("SYPRIZERETURN01", QrcodeUniqueCode.STATUS_UNREPORTED);
        returned.setReturnFlag("1");
        returned.setReturnTime(LocalDateTime.now());
        TenantHelper.dynamic(TENANT_A, () -> {
            codeMapper.insert(claimed);
            codeMapper.insert(reported);
            codeMapper.insert(otherCode);
            codeMapper.insert(returned);
        });

        QrcodeWeworkBind claimedBind = customerService.attach(claimed, customer, null, "ADD_EVENT");
        customerService.attach(reported, customer, null, "OAUTH_EXISTING");
        customerService.attach(otherCode, customer, null, "OAUTH_EXISTING");
        QrcodeWeworkBind otherBind = customerService.attach(otherCode, other, null, "ADD_EVENT");
        customerService.attach(returned, customer, null, "OAUTH_EXISTING");

        claimed.setClaimBindId(claimedBind.getId());
        claimed.setClaimAmount(188);
        claimed.setClaimTime(LocalDateTime.now());
        TenantHelper.dynamic(TENANT_A, () -> codeMapper.updateById(claimed));
        otherCode.setClaimBindId(otherBind.getId());
        otherCode.setClaimAmount(19900);
        otherCode.setClaimTime(LocalDateTime.now());
        TenantHelper.dynamic(TENANT_A, () -> codeMapper.updateById(otherCode));

        List<CustomerPrizeView> prizes = prizeService.listForCustomer(TENANT_A, customer.getId());

        assertEquals(4, prizes.size());
        CustomerPrizeView claimedView = prizes.stream()
            .filter(item -> item.codeId().equals(claimed.getId())).findFirst().orElseThrow();
        assertEquals("CLAIMED", claimedView.displayStatus());
        assertEquals(188, claimedView.claimAmountFen());
        assertTrue(claimedView.winnerCurrentCustomer());
        CustomerPrizeView reportedView = prizes.stream()
            .filter(item -> item.codeId().equals(reported.getId())).findFirst().orElseThrow();
        assertEquals("WAIT_CLAIM", reportedView.displayStatus());
        assertNull(reportedView.claimAmountFen());
        assertFalse(reportedView.winnerCurrentCustomer());
        CustomerPrizeView otherView = prizes.stream()
            .filter(item -> item.codeId().equals(otherCode.getId())).findFirst().orElseThrow();
        assertEquals("CLAIMED", otherView.displayStatus());
        assertNull(otherView.claimAmountFen());
        assertFalse(otherView.winnerCurrentCustomer());
        CustomerPrizeView returnedView = prizes.stream()
            .filter(item -> item.codeId().equals(returned.getId())).findFirst().orElseThrow();
        assertEquals("RETURNED", returnedView.displayStatus());
        assertFalse(returnedView.claimable());
        assertNull(returnedView.claimAmountFen());
    }

    @Test
    void prizePagesAndResultApisEnforceSessionAndTicketScope() throws Exception {
        QrcodeWeworkCustomer customer = customerService.ensureCustomer(
            TENANT_A, "wm-prize-http", "staff", "OAUTH_EXISTING");
        QrcodeUniqueCode code = code("SYPRIZEHTTP001", QrcodeUniqueCode.STATUS_REPORTED);
        QrcodeUniqueCode unrelated = code("SYPRIZEHTTP002", QrcodeUniqueCode.STATUS_REPORTED);
        TenantHelper.dynamic(TENANT_A, () -> {
            codeMapper.insert(code);
            codeMapper.insert(unrelated);
        });
        QrcodeWeworkBind bind = customerService.attach(code, customer, null, "OAUTH_EXISTING");
        String sessionId = sessionService.createSession(customer.getId(), TENANT_A,
            customer.getExternalUseridHash());
        Cookie cookie = new Cookie(QrcodeCustomerSessionService.SESSION_COOKIE, sessionId);

        MvcResult prizes = mockMvc.perform(get("/fawrs/qrcode/prizes").cookie(cookie)).andReturn();
        assertEquals(200, prizes.getResponse().getStatus(), prizes.getResponse().getContentAsString());
        String html = prizes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(html.contains("SYPRIZEHTTP001"), html);
        assertFalse(html.contains("wm-prize-http"), "顾客 H5 不得显示完整 external_userid");

        MvcResult result = mockMvc.perform(get("/fawrs/qrcode/claim/result")
                .param("codeId", code.getId().toString()).cookie(cookie)).andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(json.contains("\"status\":\"WAIT_CLAIM\""), json);

        MvcResult forbidden = mockMvc.perform(get("/fawrs/qrcode/claim/result")
                .param("codeId", unrelated.getId().toString()).cookie(cookie)).andReturn();
        assertEquals(403, forbidden.getResponse().getStatus(), forbidden.getResponse().getContentAsString());

        String token = claimTicketService.issue(bind.getId(), code.getId()).token();
        MvcResult ticketResult = mockMvc.perform(get("/fawrs/qrcode/claim/result")
                .param("token", token)).andReturn();
        assertEquals(200, ticketResult.getResponse().getStatus(), ticketResult.getResponse().getContentAsString());

        MvcResult badToken = mockMvc.perform(get("/fawrs/qrcode/claim/result")
                .param("token", "v1.1.2.3.invalid")).andReturn();
        assertEquals(403, badToken.getResponse().getStatus(), badToken.getResponse().getContentAsString());
    }

    private QrcodeUniqueCode code(String value, String status) {
        QrcodeUniqueCode code = new QrcodeUniqueCode();
        code.setTenantId(TENANT_A);
        code.setUniqueValue(value);
        code.setBarcode("690000000001");
        code.setProductId(900001L);
        code.setSkuId(900001L);
        code.setActivityId(900001L);
        code.setBatchId(900001L);
        code.setStatus(status);
        code.setReturnFlag("0");
        code.setCreateTime(LocalDateTime.now());
        code.setUpdateTime(LocalDateTime.now());
        return code;
    }
}
