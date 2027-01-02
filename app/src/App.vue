<script setup lang="ts">
import { onLaunch, onShow, onHide } from "@dcloudio/uni-app";
import { loadBrand } from '@/store/brand';
import { getUser } from '@/store/user';
import { correctWorkspace } from '@/store/workspace';
onLaunch(() => {
  console.log("App Launch");
  const user = getUser();
  if (user?.identity) {
    correctWorkspace(user.identity);
  }
  if (user?.tenantId) {
    void loadBrand(false, user.tenantId);
  }
});
onShow(() => {
  console.log("App Show");
});
onHide(() => {
  console.log("App Hide");
});
</script>
<style>
page {
  --f-bg: #f3f5f3;
  --f-surface: #fbfcfa;
  --f-surface-2: #e7ebe8;
  --f-text: #111b20;
  --f-text-2: #4d5b61;
  --f-muted: #68757a;
  --f-line: #dce2df;
  --f-primary: #ef5a2a;
  --f-primary-contrast: #ffffff;
  --f-accent: #ef5a2a;
  --f-hero: #12232b;
  --f-hero-text: #f7f8f4;
  --f-hero-muted: #aab8ba;
  --f-success: #28765b;
  --f-warning: #b6431d;
  --f-danger: #cf443c;
  --f-primary-soft: #fbe9e3;
  --f-success-soft: #e7f3ec;
  --f-warning-soft: #fbf0e3;
  --f-danger-soft: #faeae8;
  --f-radius: 12rpx;
  --f-radius-lg: 20rpx;
  --f-shadow: 0 8rpx 24rpx rgba(17, 27, 32, .06);
  min-height: 100%;
  background: var(--f-bg);
  color: var(--f-text);
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Microsoft YaHei", sans-serif;
  font-size: 28rpx;
}

view, text, input, textarea, button, scroll-view { box-sizing: border-box; }
button { margin: 0; padding: 0; font: inherit; }
button::after { border: 0; }
input, textarea { color: var(--f-text); }

.f-page {
  min-height: 100vh;
  padding: 28rpx 24rpx calc(48rpx + env(safe-area-inset-bottom));
  background: var(--f-bg);
  color: var(--f-text);
}
.f-card {
  background: var(--f-surface);
  border: 1rpx solid var(--f-line);
  border-radius: var(--f-radius);
  box-shadow: var(--f-shadow);
}
.f-eyebrow {
  color: var(--f-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 19rpx;
  font-weight: 600;
  letter-spacing: 2rpx;
  text-transform: uppercase;
}
.f-muted { color: var(--f-muted); }
.f-code {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 22rpx;
  letter-spacing: .5rpx;
}
.f-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 34rpx 2rpx 18rpx;
}
.f-section-title { font-size: 29rpx; font-weight: 650; color: var(--f-text); }
.f-section-link { color: var(--f-muted); font-size: 22rpx; }
.f-primary-btn {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: var(--f-radius);
  background: var(--f-primary);
  color: var(--f-primary-contrast);
  font-size: 29rpx;
  font-weight: 650;
  text-align: center;
}
.f-primary-btn[disabled] { opacity: .5; }
.f-secondary-btn {
  height: 80rpx;
  line-height: 80rpx;
  border: 1rpx solid var(--f-line);
  border-radius: var(--f-radius);
  background: var(--f-surface);
  color: var(--f-text);
  font-size: 27rpx;
  text-align: center;
}
.f-field { margin-bottom: 26rpx; }
.f-field-label { display: block; margin-bottom: 12rpx; color: var(--f-text-2); font-size: 24rpx; }
.f-input {
  width: 100%;
  height: 88rpx;
  padding: 0 24rpx;
  border: 1rpx solid var(--f-line);
  border-radius: var(--f-radius);
  background: var(--f-surface-2);
  font-size: 29rpx;
}
.f-empty, .f-loading {
  padding: 72rpx 24rpx;
  color: var(--f-muted);
  font-size: 25rpx;
  text-align: center;
}
.f-tag {
  display: inline-flex;
  align-items: center;
  min-height: 38rpx;
  padding: 4rpx 12rpx;
  border-radius: 6rpx;
  background: var(--f-surface-2);
  color: var(--f-muted);
  font-size: 21rpx;
}
.f-tag-danger { background: color-mix(in srgb, var(--f-danger) 12%, transparent); color: var(--f-danger); }
.f-tag-success { background: color-mix(in srgb, var(--f-success) 12%, transparent); color: var(--f-success); }

/* #ifdef H5 */
html, body, #app { min-height: 100%; background: #f3f5f3; }
body { margin: 0; }
/* #endif */
</style>
