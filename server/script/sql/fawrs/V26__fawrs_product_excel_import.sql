-- 商品 Excel 新增导入：扩展鞋服资料字段，商品身份键调整为企业+品牌+货号
ALTER TABLE product
    ADD COLUMN subcategory varchar(64) NOT NULL DEFAULT '' COMMENT '小类' AFTER category,
    ADD COLUMN series varchar(64) NOT NULL DEFAULT '' COMMENT '系列' AFTER season,
    ADD COLUMN wave varchar(64) NOT NULL DEFAULT '' COMMENT '波段' AFTER series;

UPDATE product SET brand = '' WHERE brand IS NULL;
ALTER TABLE product MODIFY COLUMN brand varchar(64) NOT NULL DEFAULT '' COMMENT '品牌';
ALTER TABLE product
    DROP INDEX uk_product_tenant_code,
    ADD UNIQUE KEY uk_product_tenant_brand_code (tenant_id, brand, code);
