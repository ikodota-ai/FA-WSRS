SELECT 'table' AS object_type, table_name AS object_name, '' AS detail
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name IN (
    'qrcode_trace_sequence', 'qrcode_batch_item', 'qrcode_print_template',
    'qrcode_add_intent', 'qrcode_payment_order'
  )
ORDER BY table_name;

SELECT 'column' AS object_type, table_name AS object_name, column_name AS detail
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND (
    (table_name = 'product' AND column_name IN ('subcategory', 'series', 'wave', 'brand'))
    OR (table_name = 'qrcode_unique_code' AND column_name IN (
      'product_id', 'sku_id', 'batch_item_id', 'claim_inflight_no', 'claim_bind_id'
    ))
    OR (table_name = 'qrcode_batch' AND column_name IN ('generate_mode', 'total_quantity'))
    OR (table_name = 'qrcode_print_template' AND column_name = 'design_json')
    OR (table_name = 'qrcode_wework_bind' AND column_name IN (
      'intent_id', 'external_userid_hash', 'openid_enc', 'openid_error'
    ))
    OR (table_name = 'tenant_wework_config' AND column_name IN (
      'contact_userids', 'pay_agent_id', 'pay_secret_enc', 'api_v2_key_enc',
      'pay_cert_enc', 'pay_cert_password_enc'
    ))
  )
ORDER BY table_name, column_name;

SELECT 'index' AS object_type, table_name AS object_name, index_name AS detail
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND (
    (table_name = 'product' AND index_name IN ('uk_product_tenant_code', 'uk_product_tenant_brand_code'))
    OR (table_name = 'qrcode_unique_code' AND index_name IN (
      'idx_quc_sku_status', 'idx_quc_batch_item', 'idx_quc_report_order',
      'idx_quc_create_time', 'idx_quc_claim_inflight'
    ))
    OR (table_name = 'qrcode_payment_order' AND index_name IN (
      'uk_qpo_mch_billno', 'idx_qpo_tenant_activity', 'idx_qpo_code',
      'idx_qpo_user_activity', 'idx_qpo_next_query'
    ))
  )
GROUP BY table_name, index_name
ORDER BY table_name, index_name;

SELECT tenant_id, brand, code, COUNT(*) AS duplicate_count
FROM product
GROUP BY tenant_id, brand, code
HAVING COUNT(*) > 1;

SELECT menu_id, menu_name, perms
FROM sys_menu
WHERE menu_id IN (901301, 901302)
ORDER BY menu_id;
