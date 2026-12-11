package org.dromara.fawrs.masterdata.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.dromara.fawrs.masterdata.domain.ProductSku;

import java.util.Map;

/**
 * ProductSku Mapper
 */
public interface ProductSkuMapper extends BaseMapper<ProductSku> {

    @Select("<script>"
        + "select b.id as barcodeId, b.barcode as barcode, s.id as skuId, s.product_id as productId, "
        + "p.brand as brand, p.code as productCode, p.name as productName, "
        + "s.color_name as colorName, s.size_name as sizeName, p.retail_price as retailPrice "
        + "from sku_barcode b "
        + "join product_sku s on s.id = b.sku_id and s.tenant_id = b.tenant_id "
        + "join product p on p.id = s.product_id and p.tenant_id = s.tenant_id "
        + "where b.tenant_id = #{tenantId} and b.barcode is not null and b.barcode &lt;&gt; '' "
        + "and s.status = '0' and p.status = '0' "
        + "<if test='keyword != null and keyword != \"\"'>"
        + "and (p.brand like concat('%', #{keyword}, '%') or p.code like concat('%', #{keyword}, '%') "
        + "or p.name like concat('%', #{keyword}, '%') or s.color_name like concat('%', #{keyword}, '%') "
        + "or s.size_name like concat('%', #{keyword}, '%') "
        + "or b.barcode like concat('%', #{keyword}, '%')) "
        + "</if>"
        + "order by s.id desc, b.is_primary desc, b.id asc"
        + "</script>")
    IPage<Map<String, Object>> selectQrcodeOptions(Page<Map<String, Object>> page,
                                                   @Param("tenantId") String tenantId,
                                                   @Param("keyword") String keyword);
}
