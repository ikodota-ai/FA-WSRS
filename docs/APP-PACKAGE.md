# 门店端 App 打包手册（M5.5）

> 适用：`app/`（uni-app Vue3+TS）。当前主交付形态为微信小程序（平台代发）与 H5，App（Android/iOS）为预留能力，本文档为出包操作手册。

## 1. 前置条件

| 项 | 说明 |
|---|---|
| HBuilderX | 最新正式版（云打包必需，账号实名认证） |
| App 图标 | 1024×1024 PNG，替换 `app/src/static/` 下占位图后在 HBuilderX「manifest 可视化 → App 图标配置」一键生成 |
| 服务端地址 | `app/src/api/request.ts` 的 `BASE_URL`（生产用环境变量或改常量指向正式域名） |
| 租户标识 | 单租户 OEM 出包时，把租户号写入 `app/src/ext.ts` 的 `ext.tenantId`（小程序代发由 ext.json 注入，App 手工注入） |

## 2. Android 云打包

1. HBuilderX 打开 `app/` → 菜单「发行 → 原生 App-云打包」。
2. 包名：`com.boxiang.fawrs.store`（OEM 贴牌时换成代理商包名）。
3. 证书：测试期用「使用 DCloud 公用证书」；正式上线用「自由证书」（keytool 生成，妥善保管别名/密码，丢失无法覆盖安装升级）。
4. 打正式包（非自定义调试基座），等待云端完成下载 `.apk`。

### 已配置的 Android 权限（manifest.json）

| 权限 | 用途 |
|---|---|
| CAMERA / FLASHLIGHT / camera.autofocus | 扫码报销售（uni.scanCode） |
| ACCESS_NETWORK_STATE / CHANGE_NETWORK_STATE | 网络状态检测（uni 内置） |
| VIBRATE | 扫码成功震动反馈 |
| WAKE_LOCK | 扫码界面常亮 |

> 上架应用市场前请在 manifest 中删除用不到的权限（READ_LOGS/GET_ACCOUNTS/WRITE_SETTINGS 等 uni 默认项），避免隐私合规驳回。

## 3. iOS 云打包

1. 需要 Apple 开发者账号（$99/年），在 HBuilderX 配置证书（.p12）与描述文件（.mobileprovision）。
2. 隐私用途描述已在 manifest 配置：
   - `NSCameraUsageDescription`：扫码报销售需要使用相机识别商品条码
   - `NSPhotoLibraryUsageDescription`：上传吊牌照片用于 OCR 识别建档
3. 上架 App Store 需补充隐私清单（Privacy Manifest，DCloud 基座 ≥iOS 17 已内置）。

## 4. 各端构建命令（CI/命令行）

```bash
cd app
npm run build:h5            # H5（部署 Nginx，反代 /store-api）
npm run build:mp-weixin     # 微信小程序（开发期手动上传；生产走平台代发流水线）
npm run build:app           # App 资源包（配合 HBuilderX 云打包/离线 SDK）
```

## 5. 验收 checklist

- [ ] 登录页品牌名/logo/主题色与租户品牌一致（ext.tenantId 生效）
- [ ] 扫码报销售、OCR 拍照上传在真机可用
- [ ] 网络断开时友好提示（request 层统一 toast）
- [ ] 版本号 versionName/versionCode 每次发版递增
