# 溯源码标签与条码级发码升级说明（2026-12-11）

## 本次内容

- 商品选项按条码逐行展示，可按条码设置数量、序号位数和批次名称；同批次自动合并。
- 新增可视化标签模板设计器，支持二维码、货号、品名、颜色、尺码、价格、条码和溯源码的绝对定位。
- 保留纯二维码 ZIP、码值 Excel 和浏览器打印；新增含商品信息的 PNG 标签图 ZIP。
- 修复未上报、无销售单关联的溯源码在“溯源码明细”中触发空指针的问题。
- 后端新增 `design_json` 字段，对应 V30；完整增量还包括 V26–V29。

本包只包含后端、Admin 和数据库脚本，不包含 H5、小程序、Nginx、`.env` 或 systemd 配置变更。

## 1. 发布前检查

先确认 RDS 已有可恢复备份，然后在目标库执行只读检查：

```bash
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < migrations/qrcode-v26-v30-preflight.sql
```

将结果与 `V26`–`V30` 脚本中的对象逐项对照：

- 已存在的表、列、索引不要重复创建；只补缺失对象。
- `product` 的重复品牌+货号查询必须为空；如有重复，先整理商品，再执行 V26 的唯一索引调整。
- V26 会删除旧唯一索引 `uk_product_tenant_code` 并新增 `uk_product_tenant_brand_code`。若新索引已存在且旧索引已删除，跳过 V26。
- V27、V28、V29 中的 `ALTER TABLE` 和菜单 SQL 同样不能盲目重复执行。
- V30 只有一条加列语句；`design_json` 已存在时跳过。

## 2. 执行缺失迁移

按 V26、V27、V28、V29、V30 的顺序执行尚未应用的脚本。例如仅缺 V30：

```bash
mysql --default-character-set=utf8mb4 -h<RDS_HOST> -u<USER> -p <DB_NAME> \
  < migrations/V30__fawrs_label_designer.sql
```

如果目标环境从未执行 V26–V29，再依次执行对应文件。每条 SQL 成功后记录版本；中途报错立即停止发布，不要跳过错误继续执行。

不要把 `fawrs-oem-seed.sql` 导入已有生产库。

## 3. 上传并替换程序

```bash
set -e
PKG=/tmp/fawrs-qrcode-label-20261211
TS=$(date +%Y%m%d-%H%M%S)
BAK=/opt/fawrs-backups/$TS

mkdir -p "$BAK/server" "$BAK/admin"
cp -a /opt/fawrs/server/ruoyi-admin.jar "$BAK/server/"
if [ -d /opt/fawrs/admin/dist ]; then
  mv /opt/fawrs/admin/dist "$BAK/admin/dist"
fi

systemctl stop fawrs-server
mkdir -p /opt/fawrs/server /opt/fawrs/admin/dist
cp -a "$PKG/ruoyi-admin.jar" /opt/fawrs/server/ruoyi-admin.jar
cp -a "$PKG/admin-dist/." /opt/fawrs/admin/dist/
chmod 644 /opt/fawrs/server/ruoyi-admin.jar
chown -R www:www /opt/fawrs/admin/dist
systemctl start fawrs-server

echo "旧版本备份：$BAK"
```

## 4. 发布验证

```bash
systemctl status fawrs-server --no-pager -l
curl 127.0.0.1:8081
journalctl -u fawrs-server -n 100 --no-pager
```

浏览器强制刷新 Admin 后验证：

1. 企业管理员进入“溯源码批次”，打开发码弹窗，搜索货号或条码，确认同 SKU 的多个条码分别出现。
2. 选择至少两个条码，设置数量、序号位数和相同批次名称，生成后确认批次明细中的条码与所选行一致。
3. 打开“打印标签”，新建模板并拖动二维码或文本，保存后重新打开，确认位置还原。
4. 分别验证浏览器打印 HTML、纯二维码 ZIP 和商品标签图 ZIP；PNG 应包含货号、颜色、尺码、品名和完整溯源码。
5. 打开“溯源码明细”，确认未上报且没有销售单的码也能正常分页，不再出现 500。
6. 用店员 H5/小程序完成一次扫码报销售，再回 Admin 核对销售单和码状态。

## 5. 回滚

将备份目录中的 `ruoyi-admin.jar` 和 `admin/dist` 复制回原位置并重启服务。新增表和列可保留，旧程序会忽略它们；不要删除 V29 的资金或发放记录，也不要删除已有溯源码、批次和商品快照。
