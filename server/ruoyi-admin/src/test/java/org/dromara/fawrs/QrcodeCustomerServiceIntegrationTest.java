package org.dromara.fawrs;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.dromara.common.tenant.helper.TenantHelper;
import org.dromara.fawrs.qrcode.domain.QrcodeUniqueCode;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkBind;
import org.dromara.fawrs.qrcode.domain.QrcodeWeworkCustomer;
import org.dromara.fawrs.qrcode.mapper.QrcodeWeworkCustomerMapper;
import org.dromara.fawrs.qrcode.service.QrcodeCustomerService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
@ActiveProfiles("test")
@Tag("dev")
@Sql(scripts = "/sql/fawrs-qrreport-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
    config = @SqlConfig(encoding = "UTF-8"))
@Sql(scripts = "/sql/fawrs-qrreport-clean.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class QrcodeCustomerServiceIntegrationTest {

    private static final String TENANT_A = "100001";
    private static final String UID = "wm-customer-identity-01";

    @Autowired
    private QrcodeCustomerService customerService;
    @Autowired
    private QrcodeWeworkCustomerMapper customerMapper;
    @Autowired
    private org.dromara.fawrs.qrcode.mapper.QrcodeUniqueCodeMapper codeMapper;
    @Autowired
    private org.dromara.fawrs.qrcode.mapper.QrcodeWeworkBindMapper bindMapper;

    @Test
    void sameCustomerIsStableAndCanAttachMultipleCodes() {
        QrcodeWeworkCustomer first = customerService.ensureCustomer(TENANT_A, UID, "staff01", "ADD_EVENT");
        QrcodeWeworkCustomer second = customerService.ensureCustomer(TENANT_A, UID, "staff01", "OAUTH_EXISTING");

        assertNotNull(first.getId());
        assertEquals(first.getId(), second.getId());
        assertEquals(1, TenantHelper.dynamic(TENANT_A, () -> customerMapper.selectCount(
            new LambdaQueryWrapper<QrcodeWeworkCustomer>()
                .eq(QrcodeWeworkCustomer::getTenantId, TENANT_A)
                .eq(QrcodeWeworkCustomer::getExternalUseridHash, DigestUtil.sha256Hex(UID)))));

        QrcodeUniqueCode codeOne = seedCode("SYCUSTOMER0001");
        QrcodeUniqueCode codeTwo = seedCode("SYCUSTOMER0002");
        QrcodeWeworkBind firstRelation = customerService.attach(codeOne, first, null, "OAUTH_EXISTING");
        QrcodeWeworkBind repeatedRelation = customerService.attach(codeOne, second, null, "OAUTH_EXISTING");
        QrcodeWeworkBind secondRelation = customerService.attach(codeTwo, first, null, "OAUTH_EXISTING");

        assertEquals(firstRelation.getId(), repeatedRelation.getId());
        assertNotEquals(firstRelation.getId(), secondRelation.getId());
        assertEquals(first.getId(), firstRelation.getCustomerId());
        assertEquals(first.getId(), secondRelation.getCustomerId());
        assertEquals(2L, TenantHelper.dynamic(TENANT_A, () -> bindMapper.selectCount(
            new LambdaQueryWrapper<QrcodeWeworkBind>()
                .eq(QrcodeWeworkBind::getCustomerId, first.getId()))));
    }

    private QrcodeUniqueCode seedCode(String uniqueValue) {
        return TenantHelper.dynamic(TENANT_A, () -> {
            QrcodeUniqueCode code = new QrcodeUniqueCode();
            code.setTenantId(TENANT_A);
            code.setUniqueValue(uniqueValue);
            code.setBarcode("690000000001");
            code.setSeqNum(1L);
            code.setSeqLen(6);
            code.setActivityId(900001L);
            code.setBatchId(900001L);
            code.setStatus(QrcodeUniqueCode.STATUS_REPORTED);
            code.setCreateTime(LocalDateTime.now());
            code.setUpdateTime(LocalDateTime.now());
            codeMapper.insert(code);
            return code;
        });
    }
}
