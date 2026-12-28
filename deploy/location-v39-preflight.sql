-- V39 顾客定位预检；以下查询结果应为空。
select table_name, column_name
from information_schema.columns
where table_schema = database()
  and (
      (table_name = 'qrcode_activity' and column_name = 'location_policy')
      or table_name = 'qrcode_location_record'
  )
order by table_name, ordinal_position;

-- 若 qrcode_location_record 已存在，进一步核对索引，不要重复执行建表。
select table_name, index_name, group_concat(column_name order by seq_in_index) as columns
from information_schema.statistics
where table_schema = database()
  and table_name = 'qrcode_location_record'
group by table_name, index_name
order by index_name;
