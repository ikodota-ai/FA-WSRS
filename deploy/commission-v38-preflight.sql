-- V38 店员佣金结构预检；在目标库执行。所有结果应为空，菜单也不应已存在。
select table_name, column_name
from information_schema.columns
where table_schema = database()
  and table_name in (
    'staff_commission_config', 'staff_commission_record', 'staff_commission_recovery',
    'staff_commission_deduction', 'staff_payout_order', 'staff_payout_item',
    'staff_receive_binding', 'staff_payout_event', 'staff_payout_audit'
  )
order by table_name, ordinal_position;

select menu_id, menu_name, perms
from sys_menu
where menu_id in (9016, 901601, 901602, 901603, 901604)
   or perms like 'fawrs:commission:%';

-- 若以上查询已有结果，请停止并核对是否为其他环境已执行的 V38，不要重复运行迁移。
