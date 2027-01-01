-- V48 修正入口体验：隐藏当前单机部署未提供的 Admin 监控与 SnailJob 控制台。
-- visible: 0=显示，1=隐藏。仅隐藏菜单，不删除权限和动态路由。
-- 已独立部署对应控制台并完成 Nginx 反代后，可按需将 visible 改回 '0'。

UPDATE sys_menu
SET visible = '1'
WHERE menu_id = 117
  AND component = 'monitor/admin/index';

UPDATE sys_menu
SET visible = '1'
WHERE menu_id = 120
  AND component = 'monitor/snailjob/index';
