<template>
  <div class="layout-navbars-breadcrumb-user-news">
    <div class="head-box">
      <div class="head-box-title">我的消息</div>
      <div class="head-box-btn" @click="handleReadAll">全部已读</div>
    </div>
    <div v-loading="state.loading" class="content-box">
      <template v-if="state.notices.length > 0">
        <div
          v-for="item in state.notices"
          :key="item.id || item.time + item.message"
          class="content-box-item"
          @click="handleClick(item)"
        >
          <div class="item-conten">
            <div class="item-title">{{ item.title || item.message }}</div>
            <div v-if="item.content" class="content-box-msg">{{ item.content }}</div>
            <div class="content-box-time">{{ item.time }}</div>
          </div>
          <el-tag :type="item.read ? 'success' : 'danger'" size="small">{{ item.read ? '已读' : '未读' }}</el-tag>
        </div>
      </template>
      <el-empty v-else description="暂无消息" />
    </div>
    <div class="foot-box" @click="goCenter">查看全部消息</div>
  </div>
</template>

<script setup lang="ts" name="layoutBreadcrumbUserNews">
import { useRouter } from 'vue-router';
import { useNoticeStore, type NoticeItem } from '@/store/modules/notice';
import { safeInternalLink } from '@/views/fawrs/notify/notifyUtils';

const router = useRouter();
const noticeStore = useNoticeStore();
const state = noticeStore.state;

const handleReadAll = async () => {
  await noticeStore.readAll();
};

const handleClick = async (item: NoticeItem) => {
  await noticeStore.markRead(item);
  const link = safeInternalLink(item.link);
  if (link) {
    router.push(link);
  }
};

const goCenter = () => {
  router.push('/fawrs/notify');
};

onMounted(() => {
  noticeStore.loadRecent().catch(() => {});
});
</script>

<style lang="scss" scoped>
.layout-navbars-breadcrumb-user-news {
  .head-box {
    display: flex;
    border-bottom: 1px solid var(--el-border-color-lighter);
    color: var(--el-text-color-primary);
    justify-content: space-between;
    height: 35px;
    align-items: center;
    .head-box-btn {
      color: var(--el-color-primary);
      font-size: 13px;
      cursor: pointer;
      opacity: 0.8;
      &:hover {
        opacity: 1;
      }
    }
  }
  .content-box {
    height: 320px;
    overflow: auto;
    font-size: 13px;
    .content-box-item {
      padding: 12px 0;
      display: flex;
      gap: 8px;
      cursor: pointer;
      border-bottom: 1px solid var(--el-border-color-lighter);
      &:last-of-type {
        border-bottom: none;
      }
      .content-box-msg {
        color: var(--el-text-color-secondary);
        margin-top: 5px;
        margin-bottom: 5px;
        display: -webkit-box;
        -webkit-line-clamp: 2;
        -webkit-box-orient: vertical;
        overflow: hidden;
      }
      .content-box-time {
        color: var(--el-text-color-secondary);
      }
      .item-conten {
        width: 100%;
        display: flex;
        flex-direction: column;
      }
      .item-title {
        font-weight: 600;
      }
    }
  }
  .foot-box {
    height: 35px;
    color: var(--el-color-primary);
    font-size: 13px;
    cursor: pointer;
    opacity: 0.8;
    display: flex;
    align-items: center;
    justify-content: center;
    border-top: 1px solid var(--el-border-color-lighter);
    &:hover {
      opacity: 1;
    }
  }
  :deep(.el-empty__description p) {
    font-size: 13px;
  }
}
</style>
