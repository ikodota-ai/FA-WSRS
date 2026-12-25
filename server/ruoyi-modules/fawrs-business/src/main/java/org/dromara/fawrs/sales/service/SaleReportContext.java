package org.dromara.fawrs.sales.service;

import org.dromara.fawrs.org.domain.Salesperson;
import org.dromara.fawrs.org.domain.Store;

/** 本次销售实际上报门店与领奖归属解析结果。 */
public record SaleReportContext(Store store, Salesperson claimOwner, String ownerSource) {
}
