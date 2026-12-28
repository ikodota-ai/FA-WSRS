package org.dromara.fawrs.qrcode.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 活码活动（领奖时间窗 + 红包规则 + 预算 + 商家范围 + 溯源开关）
 */
@Data
@TableName("qrcode_activity")
public class QrcodeActivity {

    /** 状态：草稿 */
    public static final String STATUS_DRAFT = "0";
    /** 状态：启用 */
    public static final String STATUS_ENABLED = "1";
    /** 状态：停用 */
    public static final String STATUS_DISABLED = "2";
    /** 状态：结束 */
    public static final String STATUS_FINISHED = "3";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String tenantId;
    /** 活动名称 */
    private String name;
    /** 状态（0草稿/1启用/2停用/3结束） */
    private String status;
    private String claimEnabled;
    /** 是否校验顾客添加当前领奖员工（0否 1是） */
    private String wecomStaffCheck;
    /** 顾客定位策略 DISABLED/BEST_EFFORT/REQUIRED，默认 BEST_EFFORT */
    private String locationPolicy;
    /** 商城分销检查模式；V35 仅支持 OFF */
    private String mallMode;
    /** 领奖开始时间 */
    private LocalDateTime claimStartTime;
    /** 领奖结束时间 */
    private LocalDateTime claimEndTime;
    /** 红包规则JSON（V32：type=pool、quantityMode=auto/manual；旧 fixed/random 仅作兼容） */
    private String rewardRule;
    /** 已停用：单码维度领奖，固定为 0 */
    private Integer perUserLimit;
    /** 预算上限（分，0=不限） */
    private Long budgetLimitFen;
    /** 已发放累计（分，发放时原子累加） */
    private Long budgetUsedFen;
    /** 适用商家（空=名下全部；否则商家id逗号分隔） */
    private String merchantScope;
    /** 溯源展示开关JSON（brand/merchant/store/reportTime） */
    private String traceConfig;
    private String remark;
    private Long createBy;
    private LocalDateTime createTime;
    private Long updateBy;
    private LocalDateTime updateTime;
    @TableLogic
    private String delFlag;

    @TableField(exist = false)
    private List<QrcodePrize> prizes;
    @TableField(exist = false)
    private Long codeTotal;
    @TableField(exist = false)
    private Long reportedTotal;

    public static boolean claimEnabled(QrcodeActivity activity) {
        return activity == null || !"0".equals(activity.getClaimEnabled());
    }

    public static final String LOCATION_DISABLED = "DISABLED";
    public static final String LOCATION_BEST_EFFORT = "BEST_EFFORT";
    public static final String LOCATION_REQUIRED = "REQUIRED";

    public static String normalizeLocationPolicy(String value) {
        if (StringUtils.isBlank(value)) {
            return LOCATION_BEST_EFFORT;
        }
        String normalized = value.trim().toUpperCase();
        if (!LOCATION_DISABLED.equals(normalized)
            && !LOCATION_BEST_EFFORT.equals(normalized)
            && !LOCATION_REQUIRED.equals(normalized)) {
            throw new ServiceException("顾客定位策略只能为 DISABLED、BEST_EFFORT 或 REQUIRED");
        }
        return normalized;
    }

    public String locationPolicyOrDefault() {
        return normalizeLocationPolicy(locationPolicy);
    }
}
