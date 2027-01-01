const PRINCIPAL_LABELS: Record<string, string> = {
  SYS_USER: '系统账号',
  SALESPERSON: '店员',
  STORE: '门店',
  MERCHANT: '商家'
};

const PRINCIPAL_TYPE_ORDER = ['SYS_USER', 'SALESPERSON', 'STORE', 'MERCHANT'];

export interface PrincipalOption {
  type: string;
  id: string | number;
  name: string;
  subtitle?: string;
  phone?: string;
  wecomUserid?: string;
}

const CHANNEL_LABELS: Record<string, string> = {
  IN_APP: '站内',
  WECOM: '企微应用',
  WECOM_BOT: '企微群',
  WECHAT_MP: '公众号',
  SMS: '短信',
  MP_SUBSCRIBE: '小程序订阅'
};

const SCENE_LABELS: Record<string, string> = {
  manual: '手动通知',
  risk_alert: '售后风控',
  low_balance: '余额不足',
  recharge_success: '充值成功',
  arrears: '欠费提醒',
  after_sale: '售后退货',
  commission: '佣金结算',
  warehouse: '仓库作业'
};

export interface SceneDefinition {
  scene: string;
  name: string;
  description?: string;
  ownerScope: string;
  frequency?: string;
  defaultChannels?: string[];
  allowedChannels?: string[];
  receiverChannels?: string[];
  configurable: boolean;
}

export interface PolicyFormRow {
  scene: string;
  enabled: boolean;
  allowedChannels: string[];
  digestTime?: string;
  smsMonthlyLimit?: number | null;
}

export function configurableScenes<T extends Pick<SceneDefinition, 'scene' | 'ownerScope' | 'configurable'>>(
  definitions: T[],
  ownerScope: string
): T[] {
  return definitions.filter((item) => item.ownerScope === ownerScope && item.configurable);
}

export function toggleChannel(channels: string[], channel: string, checked: boolean): string[] {
  const current = new Set(channels);
  if (checked) current.add(channel);
  else current.delete(channel);
  return [...current];
}

export function validatePolicyRows(rows: PolicyFormRow[]): string | null {
  for (const row of rows) {
    if (row.enabled && (!row.allowedChannels || row.allowedChannels.length === 0)) {
      return `${row.scene} 启用时至少选择一个通道`;
    }
    if (row.digestTime && !/^([01]\d|2[0-3]):[0-5]\d$/.test(row.digestTime)) {
      return `${row.scene} 的汇总时间必须使用 HH:mm 格式`;
    }
    if (row.smsMonthlyLimit !== undefined && row.smsMonthlyLimit !== null && row.smsMonthlyLimit < 0) {
      return `${row.scene} 的短信月限额不能小于 0`;
    }
  }
  return null;
}

export const NOTIFY_CHANNEL_GUIDES = [
  {
    channel: 'IN_APP',
    owner: '本企业即可配置',
    location: '通知中心 → 接收人',
    description: '企业后台仅维护内部系统账号；商家、门店和店员在各自门店端管理本人通知。消息进入顶部铃铛和“我的消息”。',
    path: ''
  },
  {
    channel: 'WECOM',
    owner: '企业管理员配置',
    location: '企微凭证 → 企业微信基础应用',
    description: '填写 corpid、应用 secret、agentid，并在接收人中填写企微成员 userid。',
    path: '/fawrs/wework-config?tab=basic',
    permission: 'fawrs:wework:config'
  },
  {
    channel: 'WECOM_BOT',
    owner: '本企业即可配置',
    location: '通知中心 → 企微群机器人',
    description: '粘贴企业微信群机器人 Webhook，并勾选需要自动推送的事件。',
    path: '/fawrs/notify?tab=bots',
    permission: 'fawrs:notify:config'
  },
  {
    channel: 'MP_SUBSCRIBE',
    owner: '企业配置模板，员工主动订阅',
    location: '通知中心 → 小程序模板',
    description: '模板 ID 必须与微信公众平台一致；员工还需在小程序消息中心点击授权，每授权一次增加一条可发送配额。',
    path: '/fawrs/notify?tab=templates',
    permission: 'fawrs:notify:config'
  },
  {
    channel: 'WECHAT_MP',
    owner: '平台运维配置',
    location: '服务器环境变量 + 平台配置中心模板 ID',
    description:
      '设置 FAWRS_INTEGRATION_MP_PROVIDER=wechat、FAWRS_INTEGRATION_MP_WECHAT_MP_APP_ID 和 MP_APP_SECRET；各事件模板 ID 在平台配置中心维护。',
    path: '/platform/config?group=notify',
    permission: 'fawrs:platform:config'
  },
  {
    channel: 'SMS',
    owner: '平台运维配置',
    location: '服务器环境变量 + 平台配置中心模板编码',
    description: '设置 FAWRS_INTEGRATION_SMS_PROVIDER=aliyun 及阿里云 AK、签名；各事件短信模板编码在平台配置中心维护。',
    path: '/platform/config?group=notify',
    permission: 'fawrs:platform:config'
  }
] as const;

export function principalTypeLabel(type?: string): string {
  return PRINCIPAL_LABELS[type || ''] || type || '外部联系人';
}

export function groupPrincipalOptions(options: PrincipalOption[]) {
  const order = [...PRINCIPAL_TYPE_ORDER, ...new Set(options.map((item) => item.type).filter((type) => !PRINCIPAL_TYPE_ORDER.includes(type)))];
  return order
    .map((type) => ({
      type,
      label: principalTypeLabel(type),
      options: options.filter((item) => item.type === type)
    }))
    .filter((group) => group.options.length > 0);
}

export function principalSelectionPatch(options: PrincipalOption[], value: string) {
  if (!value) return {};
  const separator = value.indexOf(':');
  if (separator < 0) return {};
  const type = value.slice(0, separator);
  const id = value.slice(separator + 1);
  const principal = options.find((item) => item.type === type && String(item.id) === id);
  if (!principal) return {};
  const patch: { name: string; phone?: string; wecomUserid?: string } = { name: principal.name };
  if (principal.phone) patch.phone = principal.phone;
  if (principal.wecomUserid) patch.wecomUserid = principal.wecomUserid;
  return patch;
}

export function channelLabel(channel?: string): string {
  return CHANNEL_LABELS[channel || ''] || channel || '-';
}

export function sceneLabel(scene?: string, definitions: Array<Pick<SceneDefinition, 'scene' | 'name'>> = []): string {
  const definition = definitions.find((item) => item.scene === scene);
  if (definition?.name) return definition.name;
  return SCENE_LABELS[scene || ''] || scene || '-';
}

export function safeInternalLink(link?: string | null): string {
  const value = (link || '').trim();
  if (!value || /[\\\u0000-\u001f\u007f]/.test(value) || /^[a-z][a-z0-9+.-]*:/i.test(value)) {
    return '';
  }
  const rooted = value.startsWith('/') ? value : `/${value}`;
  return rooted.startsWith('//') ? '' : rooted;
}

export function unreadBadge(count: number): string {
  if (!count || count <= 0) return '';
  return count > 99 ? '99+' : String(count);
}
