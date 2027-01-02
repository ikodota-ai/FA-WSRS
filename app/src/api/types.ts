// 门店端 API 类型定义

export interface R<T = any> {
  code: number;
  msg: string;
  data: T;
}

export interface TableData<T = any> {
  total: number;
  rows: T[];
  code: number;
  msg: string;
}

export type StoreIdentity = 'merchant' | 'store' | 'staff' | 'employee';

export interface LoginResult {
  access_token: string;
  clientId: string;
  identity: StoreIdentity;
  displayName: string;
  merchantId?: number;
  storeId?: number;
  salespersonId?: number;
  storeCode?: string;
  storeName?: string;
  tenantId?: string;
  username?: string;
  permissions?: string[];
}

export interface BrandInfo {
  platformName: string;
  logo: string;
  servicePhone: string;
  themeColor?: string;
  mobileTemplate?: string;
}

export interface BarcodeResolve {
  barcode: string;
  skuId: number;
  productCode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  retailPrice: string;
  sku?: {
    id: number;
    productId: number;
    colorName: string;
    sizeName: string;
  };
  /** 溯源码命中时返回（traceCodes 随提交上报） */
  qrcode?: {
    traceCode: string;
    uniqueValue: string;
    skuId?: number;
    activityId: number;
  };
}

export interface SaleOrderVO {
  id: number;
  orderNo: string;
  storeId: number;
  merchantId?: number | null;
  businessChannel?: string;
  reportOperatorName?: string;
  status: string;
  source: string;
  totalQty: number;
  totalAmount: string;
  bizDate: string;
  erpSyncStatus: string;
  createTime: string;
}

export interface SaleItemVO {
  id: number;
  barcode: string;
  productCode: string;
  productName: string;
  colorName: string;
  sizeName: string;
  qty: number;
  returnedQty: number;
  unitPrice: string;
  amount: string;
}

export interface SaleQrcodeVO {
  linkId: number;
  orderItemId: number;
  codeId: number;
  uniqueValue: string;
  cycleId?: number;
  cycleNo?: number;
  cycleStatus?: string;
  rewardOutcome?: string;
  returned: boolean;
}

export interface SaleDetail {
  order: SaleOrderVO;
  items: SaleItemVO[];
  salespersons: { id: number; salespersonName: string }[];
  storeName: string;
  qrcodes?: SaleQrcodeVO[];
}

export interface ReturnCodeResolve {
  codeId: number;
  cycleId: number;
  orderItemId: number;
  uniqueValue: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
}

export interface SubmitResult {
  orderId: number;
  orderNo: string;
  duplicated: boolean;
}

/** OCR 吊牌识别草稿（不落库，人工核对后随报单提交） */
export interface OcrDraft {
  image: string;
  imageUrl: string;
  barcode: string;
  productCode: string;
  productName: string;
  colorName: string;
  sizeNames: string[];
  retailPrice: string;
  rawText: string;
  mock: boolean;
}

/** 退货/作废提交结果 */
export interface ReturnResult {
  returnId: number;
  returnNo: string;
  type: string;
  totalQty: number;
  totalAmount: string;
  duplicated: boolean;
}

/** 营业员 */
export interface Salesperson {
  id: number;
  storeId: number;
  name: string;
  status: string;
  isDefault: string;
  wecomUserId?: string;
  wecomQrUrl?: string;
  createTime: string;
}

export interface StoreOption {
  id: number;
  merchantId?: number | null;
  code: string;
  name: string;
  orgType?: 'STORE' | 'WAREHOUSE';
  contactName?: string;
  contactPhone?: string;
  status: string;
  accountSalespersonId?: number;
}

export interface WarehouseScanResult {
  barcode?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  skuId?: number;
  qrcode?: {
    uniqueValue: string;
    traceCode?: string;
    skuId?: number;
    activityId?: number;
  };
}

export interface WarehouseReturnScanResult {
  orderId: number;
  orderNo: string;
  orderItemId: number;
  codeId: number;
  cycleId: number;
  uniqueValue: string;
  cycleStatus?: string;
  rewardOutcome?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
}

export interface WarehouseShipResult {
  orderId: number;
  orderNo: string;
  totalQty?: number;
  duplicated?: boolean;
}
