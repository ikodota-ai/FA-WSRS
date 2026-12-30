import { defineStore } from 'pinia';
import { reactive } from 'vue';
import { getMyNotifyPage, getMyUnreadCount, readAllMyNotify, readMyNotify } from '@/api/fawrs/notify';

export interface NoticeItem {
  id?: number;
  title?: string;
  content?: string;
  message?: string;
  link?: string;
  scene?: string;
  read: boolean;
  readTime?: string;
  time: string;
  createTime?: string;
}

export const useNoticeStore = defineStore('notice', () => {
  const state = reactive({
    notices: [] as NoticeItem[],
    unreadCount: 0,
    loading: false
  });

  const applyUnreadCount = (value: unknown) => {
    const count = Number(value || 0);
    state.unreadCount = Number.isFinite(count) ? count : 0;
  };

  const refreshUnread = async () => {
    try {
      const res: any = await getMyUnreadCount();
      applyUnreadCount(res.data?.unreadCount ?? res.data);
    } catch {
      return;
    }
  };

  const loadRecent = async () => {
    state.loading = true;
    try {
      const res: any = await getMyNotifyPage({ pageNum: 1, pageSize: 8 });
      state.notices = (res.rows || []).map((row: any) => ({
        id: row.id,
        title: row.title,
        content: row.content,
        message: row.title || row.content || row.scene || '新通知',
        link: row.link,
        scene: row.scene,
        read: Boolean(row.readTime),
        readTime: row.readTime,
        time: row.createTime || '',
        createTime: row.createTime
      }));
      await refreshUnread();
    } finally {
      state.loading = false;
    }
  };

  const markRead = async (notice: NoticeItem) => {
    if (notice.read) return;
    if (notice.id) {
      await readMyNotify(notice.id);
    }
    notice.read = true;
    notice.readTime = notice.readTime || new Date().toISOString();
    state.unreadCount = Math.max(0, state.unreadCount - 1);
  };

  const readAll = async () => {
    if (state.unreadCount > 0 || state.notices.some((item) => !item.read)) {
      await readAllMyNotify();
    }
    state.notices.forEach((item) => {
      item.read = true;
    });
    state.unreadCount = 0;
  };

  const addNotice = (notice: NoticeItem) => {
    state.notices.unshift(notice);
    state.unreadCount += notice.read ? 0 : 1;
  };

  const removeNotice = (notice: NoticeItem) => {
    const index = state.notices.indexOf(notice);
    if (index >= 0) state.notices.splice(index, 1);
  };

  const clearNotice = () => {
    state.notices = [];
    state.unreadCount = 0;
  };

  return {
    state,
    refreshUnread,
    loadRecent,
    markRead,
    addNotice,
    removeNotice,
    readAll,
    clearNotice
  };
});
