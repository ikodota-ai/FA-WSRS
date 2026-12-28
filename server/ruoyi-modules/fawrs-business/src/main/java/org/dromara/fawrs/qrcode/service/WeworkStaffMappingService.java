package org.dromara.fawrs.qrcode.service;

import cn.hutool.json.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.fawrs.org.domain.Merchant;
import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;
import org.dromara.fawrs.org.mapper.MerchantMapper;
import org.dromara.fawrs.org.mapper.SalespersonMapper;
import org.dromara.fawrs.org.mapper.StoreMapper;
import org.dromara.fawrs.org.service.SalespersonWecomService;
import org.dromara.fawrs.qrcode.domain.TenantWeworkConfig;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.MemberView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.QrView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.StaffView;
import org.dromara.fawrs.qrcode.dto.WeworkStaffModels.SyncResult;
import org.dromara.fawrs.scope.UserScope;
import org.dromara.fawrs.scope.UserScopeService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WeworkStaffMappingService {

    private static final Pattern WEWORK_ERROR_CODE = Pattern.compile("errcode=(\\d+)");

    private final TenantWeworkConfigService configService;
    private final WeworkApiClient wecomApiClient;
    private final SalespersonWecomService wecomService;
    private final SalespersonMapper salespersonMapper;
    private final StoreMapper storeMapper;
    private final MerchantMapper merchantMapper;
    private final UserScopeService userScopeService;

    public SyncResult syncMembers(String tenantId, UserScope scope) {
        TenantWeworkConfig config = configService.getByTenant(tenantId);
        if (config == null) {
            throw new ServiceException("请先保存企业微信基础凭证");
        }
        List<StaffView> staff = listStaff(tenantId, scope, null, null, null, false);
        Map<String, StaffView> boundByUserid = new LinkedHashMap<>();
        Map<String, List<StaffView>> unboundByName = new HashMap<>();
        for (StaffView row : staff) {
            if (StringUtils.isNotBlank(row.wecomUserid())) {
                boundByUserid.putIfAbsent(row.wecomUserid().trim(), row);
            } else if (StringUtils.isNotBlank(row.staffName())) {
                unboundByName.computeIfAbsent(normalizeName(row.staffName()), key -> new ArrayList<>()).add(row);
            }
        }

        List<MemberView> members = new ArrayList<>();
        int detailFailureCount = 0;
        Integer firstDetailErrorCode = null;
        for (String userid : wecomApiClient.listFollowUsers(config)) {
            String name = null;
            String avatar = null;
            boolean detailAvailable = true;
            try {
                WeworkApiClient.WeworkUserDetail detail = wecomApiClient.getUserDetail(config, userid);
                name = detail.name();
                avatar = detail.avatar();
            } catch (RuntimeException ex) {
                detailAvailable = false;
                detailFailureCount++;
                if (firstDetailErrorCode == null) {
                    firstDetailErrorCode = extractErrorCode(ex);
                }
            }

            StaffView bound = boundByUserid.get(userid);
            Long suggestedId = null;
            String suggestedName = null;
            String suggestionReason = null;
            if (bound == null && detailAvailable && StringUtils.isNotBlank(name)) {
                List<StaffView> candidates = unboundByName.getOrDefault(
                    normalizeName(name), List.of());
                if (candidates.size() == 1) {
                    StaffView suggested = candidates.get(0);
                    suggestedId = suggested.salespersonId();
                    suggestedName = suggested.staffName();
                    suggestionReason = "UNIQUE_NAME";
                }
            }
            members.add(new MemberView(
                userid,
                name,
                avatar,
                detailAvailable,
                bound == null ? null : bound.salespersonId(),
                bound == null ? null : bound.staffName(),
                bound == null ? null : bound.storeName(),
                suggestedId,
                suggestedName,
                suggestionReason,
                bound != null && bound.bindingDuplicate()
            ));
        }
        return new SyncResult(LocalDateTime.now(), detailFailureCount, firstDetailErrorCode, members);
    }

    public List<StaffView> listStaff(String tenantId, UserScope scope,
                                     String keyword, Long merchantId, Long storeId,
                                     boolean unboundOnly) {
        QueryWrapper<Store> storeQuery = new QueryWrapper<>();
        storeQuery.eq("tenant_id", tenantId);
        if (merchantId != null) {
            storeQuery.eq("merchant_id", merchantId);
        }
        if (storeId != null) {
            storeQuery.eq("id", storeId);
        }
        userScopeService.applyStoreQuery(storeQuery, "merchant_id", "id", scope);
        List<Store> stores = storeMapper.selectList(storeQuery);
        if (stores == null || stores.isEmpty()) {
            return List.of();
        }

        Map<Long, Store> storeMap = stores.stream()
            .collect(Collectors.toMap(Store::getId, Function.identity(), (left, right) -> left));
        Set<Long> storeIds = storeMap.keySet();
        QueryWrapper<Salesperson> staffQuery = new QueryWrapper<>();
        staffQuery.eq("tenant_id", tenantId)
            .in("store_id", storeIds)
            .orderByAsc("store_id", "id");
        List<Salesperson> staff = salespersonMapper.selectList(staffQuery);
        if (staff == null || staff.isEmpty()) {
            return List.of();
        }

        Map<String, Long> bindingCounts = loadBindingCounts(tenantId);
        Set<Long> merchantIds = stores.stream().map(Store::getMerchantId)
            .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Merchant> merchantMap = Map.of();
        if (!merchantIds.isEmpty()) {
            QueryWrapper<Merchant> merchantQuery = new QueryWrapper<>();
            merchantQuery.eq("tenant_id", tenantId).in("id", merchantIds);
            List<Merchant> merchants = merchantMapper.selectList(merchantQuery);
            if (merchants != null) {
                merchantMap = merchants.stream()
                    .collect(Collectors.toMap(Merchant::getId, Function.identity(), (left, right) -> left));
            }
        }

        String normalizedKeyword = StringUtils.trimToEmpty(keyword).toLowerCase(Locale.ROOT);
        List<StaffView> result = new ArrayList<>();
        for (Salesperson row : staff) {
            Store store = storeMap.get(row.getStoreId());
            if (store == null) {
                continue;
            }
            Merchant merchant = merchantMap.get(store.getMerchantId());
            String merchantName = merchant == null ? null : merchant.getName();
            String userid = StringUtils.trimToNull(row.getWecomUserid());
            if (unboundOnly && userid != null) {
                continue;
            }
            if (!normalizedKeyword.isEmpty()
                && !contains(row.getName(), normalizedKeyword)
                && !contains(store.getName(), normalizedKeyword)
                && !contains(merchantName, normalizedKeyword)
                && !contains(userid, normalizedKeyword)) {
                continue;
            }
            result.add(new StaffView(
                row.getId(),
                row.getName(),
                store.getId(),
                store.getName(),
                store.getMerchantId(),
                merchantName,
                row.getStatus(),
                userid,
                StringUtils.trimToNull(row.getWecomQrUrl()),
                userid != null && bindingCounts.getOrDefault(userid, 0L) > 1
            ));
        }
        return result;
    }

    public void bind(String tenantId, UserScope scope, Long salespersonId, String userid) {
        Salesperson staff = requireVisibleStaff(tenantId, scope, salespersonId);
        wecomService.bindUserid(tenantId, salespersonId, staff.getStoreId(), userid, scope);
    }

    public QrView generateQr(String tenantId, UserScope scope,
                             Long salespersonId, boolean forceRefresh) {
        Salesperson staff = requireVisibleStaff(tenantId, scope, salespersonId);
        String existingQrUrl = StringUtils.trimToNull(staff.getWecomQrUrl());
        if (!forceRefresh && existingQrUrl != null) {
            return new QrView(staff.getId(), staff.getWecomUserid(), existingQrUrl);
        }
        if (StringUtils.isBlank(staff.getWecomUserid())) {
            throw new ServiceException("请先为店员绑定企微成员，再生成专属二维码");
        }

        TenantWeworkConfig config = configService.getByTenant(tenantId);
        JSONObject result = wecomApiClient.addFixedContactWay(config, staff.getWecomUserid());
        String qrUrl = result == null ? null : result.getStr("qr_code");
        if (StringUtils.isBlank(qrUrl)) {
            throw new ServiceException("企业微信未返回可用的联系我二维码");
        }
        wecomService.updateQrUrl(tenantId, staff.getId(), staff.getStoreId(), qrUrl);
        return new QrView(staff.getId(), staff.getWecomUserid(), qrUrl);
    }

    private Salesperson requireVisibleStaff(String tenantId, UserScope scope, Long salespersonId) {
        Salesperson staff = salespersonMapper.selectById(salespersonId);
        if (staff == null || !Objects.equals(tenantId, staff.getTenantId())) {
            throw new ServiceException("店员不存在或不属于当前企业");
        }
        Store store = storeMapper.selectById(staff.getStoreId());
        if (store == null || !Objects.equals(tenantId, store.getTenantId())) {
            throw new ServiceException("店员所属门店不存在");
        }
        userScopeService.checkStoreVisible(scope, store.getMerchantId(), store.getId());
        return staff;
    }

    private Map<String, Long> loadBindingCounts(String tenantId) {
        QueryWrapper<Salesperson> query = new QueryWrapper<>();
        query.eq("tenant_id", tenantId)
            .isNotNull("wecom_userid")
            .ne("wecom_userid", "");
        List<Salesperson> allBound = salespersonMapper.selectList(query);
        if (allBound == null || allBound.isEmpty()) {
            return Map.of();
        }
        return allBound.stream()
            .map(Salesperson::getWecomUserid)
            .filter(StringUtils::isNotBlank)
            .map(String::trim)
            .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    private boolean contains(String value, String normalizedKeyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(normalizedKeyword);
    }

    private String normalizeName(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    private Integer extractErrorCode(RuntimeException exception) {
        Matcher matcher = WEWORK_ERROR_CODE.matcher(Objects.toString(exception.getMessage(), ""));
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }
}
