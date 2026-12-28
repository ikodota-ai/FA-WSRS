package org.dromara.fawrs.org.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.scope.UserScope;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SalespersonWecomService {

    private static final int USERID_MAX_LENGTH = 128;
    private static final int QR_URL_MAX_LENGTH = 512;

    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final WecomTenantLock tenantLock;

    public Salesperson requireBelonging(String tenantId, Long salespersonId, Long storeId) {
        Salesperson staff = salespersonMapper.selectById(salespersonId);
        if (staff == null
            || !Objects.equals(tenantId, staff.getTenantId())
            || !Objects.equals(storeId, staff.getStoreId())) {
            throw new ServiceException("店员不存在或不属于当前门店");
        }
        return staff;
    }

    public void bindUserid(String tenantId, Long salespersonId, Long storeId,
                           String rawUserid, UserScope scope) {
        Salesperson existing = requireBelonging(tenantId, salespersonId, storeId);
        String userid = normalizeUserid(rawUserid);
        boolean useridChanged = !Objects.equals(existing.getWecomUserid(), userid);
        String qrUrl = useridChanged ? null : existing.getWecomQrUrl();
        tenantLock.runLocked(tenantId, () -> {
            ensureUseridAvailable(tenantId, existing, userid, useridChanged, scope);
            updateProfile(tenantId, existing.getId(), storeId, userid, qrUrl);
            return null;
        });
    }

    public void updateManualProfile(String tenantId, Long salespersonId, Long storeId,
                                    String rawUserid, String rawQrUrl, UserScope scope) {
        Salesperson existing = requireBelonging(tenantId, salespersonId, storeId);
        String userid = normalizeUserid(rawUserid);
        String submittedQrUrl = normalizeQrUrl(rawQrUrl);
        boolean useridChanged = !Objects.equals(existing.getWecomUserid(), userid);
        String qrUrl = useridChanged && Objects.equals(existing.getWecomQrUrl(), submittedQrUrl)
            ? null : submittedQrUrl;
        tenantLock.runLocked(tenantId, () -> {
            ensureUseridAvailable(tenantId, existing, userid, useridChanged, scope);
            updateProfile(tenantId, existing.getId(), storeId, userid, qrUrl);
            return null;
        });
    }

    public void updateQrUrl(String tenantId, Long salespersonId, Long storeId, String qrUrl) {
        requireBelonging(tenantId, salespersonId, storeId);
        String normalizedQrUrl = normalizeQrUrl(qrUrl);
        if (normalizedQrUrl == null) {
            throw new ServiceException("员工二维码地址不能为空");
        }
        UpdateWrapper<Salesperson> update = new UpdateWrapper<>();
        update.eq("id", salespersonId)
            .eq("tenant_id", tenantId)
            .eq("store_id", storeId)
            .set("wecom_qr_url", normalizedQrUrl)
            .set("update_time", LocalDateTime.now());
        salespersonMapper.update(null, update);
    }

    private void ensureUseridAvailable(String tenantId, Salesperson existing, String userid,
                                       boolean useridChanged, UserScope scope) {
        if (!useridChanged || StringUtils.isBlank(userid)) {
            return;
        }
        QueryWrapper<Salesperson> query = new QueryWrapper<>();
        query.eq("tenant_id", tenantId)
            .eq("wecom_userid", userid)
            .ne("id", existing.getId())
            .last("limit 1");
        Salesperson occupier = salespersonMapper.selectOne(query);
        if (occupier != null) {
            throw new ServiceException(conflictMessage(occupier, scope));
        }
    }

    private String conflictMessage(Salesperson occupier, UserScope scope) {
        String generic = "该企微成员已绑定其他店员，请先解绑";
        Store store = storeMapper.selectById(occupier.getStoreId());
        if (store == null || !scope.storeVisible(store.getMerchantId(), store.getId())) {
            return generic;
        }
        Merchant merchant = merchantMapper.selectById(store.getMerchantId());
        String merchantName = merchant == null ? "未知商家" : merchant.getName();
        return generic + "：" + merchantName + " / " + store.getName() + " / " + occupier.getName();
    }

    private void updateProfile(String tenantId, Long salespersonId, Long storeId,
                                String userid, String qrUrl) {
        UpdateWrapper<Salesperson> update = new UpdateWrapper<>();
        update.eq("id", salespersonId)
            .eq("tenant_id", tenantId)
            .eq("store_id", storeId)
            .set("wecom_userid", userid)
            .set("wecom_qr_url", qrUrl)
            .set("update_time", LocalDateTime.now());
        salespersonMapper.update(null, update);
    }

    private String normalizeUserid(String rawUserid) {
        String userid = StringUtils.trimToNull(rawUserid);
        if (userid != null && userid.length() > USERID_MAX_LENGTH) {
            throw new ServiceException("企微成员 userid 不能超过 128 个字符");
        }
        return userid;
    }

    private String normalizeQrUrl(String rawQrUrl) {
        String qrUrl = StringUtils.trimToNull(rawQrUrl);
        if (qrUrl != null && qrUrl.length() > QR_URL_MAX_LENGTH) {
            throw new ServiceException("员工二维码地址不能超过 512 个字符");
        }
        return qrUrl;
    }
}
