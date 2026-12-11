-- V31 执行前预检：在目标库执行，核对“应存在/应缺失”的对象。
-- V31 不是幂等迁移：仅执行缺失部分，已存在的列或索引不要重复 ADD。

SELECT 'table_exists' AS check_type, table_name AS object_name, '' AS detail
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name = 'qrcode_item_sequence';

SELECT table_name, column_name, is_nullable, column_type, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND (
    (table_name = 'qrcode_activity' AND column_name IN ('claim_enabled', 'reward_rule'))
    OR (table_name = 'qrcode_batch' AND column_name IN ('trace_enabled', 'item_enabled'))
    OR (table_name = 'qrcode_batch_item' AND column_name IN (
      'seq_len', 'seq_start', 'seq_end', 'item_seq_len', 'item_seq_start', 'item_seq_end'
    ))
    OR (table_name = 'qrcode_unique_code' AND column_name IN (
      'unique_value', 'seq_num', 'seq_len', 'item_code', 'item_seq_num', 'item_seq_len'
    ))
  )
ORDER BY table_name, column_name;

SELECT table_name, index_name, non_unique, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS columns
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND (
    (table_name = 'qrcode_unique_code' AND index_name IN (
      'uk_quc_value', 'uk_quc_tenant_item', 'idx_quc_tenant_item_barcode'
    ))
    OR (table_name = 'qrcode_item_sequence' AND index_name = 'uk_qis_tenant_barcode')
  )
GROUP BY table_name, index_name, non_unique
ORDER BY table_name, index_name;

SET @v31_item_code_exists = (
  SELECT COUNT(*)
  FROM information_schema.columns
  WHERE table_schema = DATABASE()
    AND table_name = 'qrcode_unique_code'
    AND column_name = 'item_code'
);

SET @v31_duplicate_sql = IF(@v31_item_code_exists > 0,
  'SELECT tenant_id, barcode, item_code, COUNT(*) AS duplicate_item_codes
   FROM qrcode_unique_code
   WHERE item_code IS NOT NULL
   GROUP BY tenant_id, barcode, item_code
   HAVING COUNT(*) > 1',
  'SELECT ''skipped'' AS check_type, ''item_code does not exist yet; duplicate check will run after V31'' AS detail'
);

PREPARE v31_preflight_stmt FROM @v31_duplicate_sql;
EXECUTE v31_preflight_stmt;
DEALLOCATE PREPARE v31_preflight_stmt;
