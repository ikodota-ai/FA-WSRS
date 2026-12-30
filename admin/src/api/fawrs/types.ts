// FA-WSRS 企业业务类型定义

export interface PageQuery {
  pageNum?: number;
  pageSize?: number;
}

export interface MerchantVO {
  id: number;
  code: string;
  username?: string;
  name: string;
  contact: string;
  phone: string;
  status: string;
  remark: string;
  createTime: string;
}

export interface MerchantForm {
  id?: number;
  code: string;
  username?: string;
  name: string;
  contact?: string;
  phone?: string;
  remark?: string;
  password?: string;
}

export interface MerchantQuery extends PageQuery {
  keyword?: string;
  status?: string;
}

export interface StoreVO {
  id: number;
  merchantId?: number | null;
  orgType?: 'STORE' | 'WAREHOUSE';
  code: string;
  name: string;
  contactName?: string;
  contactPhone?: string;
  province: string;
  city: string;
  district: string;
  address: string;
  status: string;
  accountSalespersonId?: number;
  createTime: string;
}

export interface StoreForm {
  id?: number;
  merchantId?: number;
  orgType?: 'STORE' | 'WAREHOUSE';
  code: string;
  name: string;
  contactName?: string;
  contactPhone?: string;
  province: string;
  city: string;
  district?: string;
  address?: string;
  rawPassword?: string;
}

export interface StoreQuery extends PageQuery {
  merchantId?: number;
  keyword?: string;
  status?: string;
  orgType?: 'STORE' | 'WAREHOUSE';
}

export interface SalespersonVO {
  id: number;
  storeId: number;
  name: string;
  isDefault: string;
  wecomUserId?: string;
  mallDistributionId?: string;
  wecomQrUrl?: string;
  status: string;
  password: string;
  createTime: string;
}

export interface ProductVO {
  id: number;
  code: string;
  name: string;
  category: string;
  subcategory: string;
  brand: string;
  year: string;
  season: string;
  series: string;
  wave: string;
  gender: string;
  fabric: string;
  supplier: string;
  retailPrice: string;
  status: string;
  remark: string;
  createTime: string;
}

export interface SkuBarcodeForm {
  barcode: string;
  barcodeType?: string;
  isPrimary?: string;
}

export interface ProductSkuForm {
  id?: number;
  colorCode: string;
  colorName: string;
  sizeCode: string;
  sizeName: string;
  barcodes: SkuBarcodeForm[];
}

export interface ProductForm {
  id?: number;
  code: string;
  name: string;
  category?: string;
  subcategory?: string;
  brand?: string;
  year?: string;
  season?: string;
  series?: string;
  wave?: string;
  gender?: string;
  fabric?: string;
  supplier?: string;
  retailPrice: string;
  remark?: string;
  skus: ProductSkuForm[];
}

export interface ProductQuery extends PageQuery {
  keyword?: string;
}

export interface ProductDetail {
  product: ProductVO;
  skus: any[];
  barcodes: any[];
}

export interface ProductImportError {
  rowNumber: number;
  barcode: string;
  message: string;
}

export interface ProductImportResult {
  total: number;
  success: number;
  failure: number;
  skipped: number;
  errors: ProductImportError[];
}

export interface SaleOrderVO {
  id: number;
  orderNo: string;
  externalOrderNo?: string;
  externalMchId?: string;
  importBatchId?: number;
  reportChannel?: string;
  storeId: number;
  merchantId?: number | null;
  merchantName?: string;
  businessChannel?: 'STORE' | 'WAREHOUSE' | 'MALL' | string;
  reportOperatorType?: string;
  reportOperatorId?: number;
  reportOperatorName?: string;
  status: string;
  source: string;
  totalQty: number;
  totalAmount: string;
  bizDate: string;
  externalSaleTime?: string;
  erpSyncStatus: string;
  createTime: string;
}

export interface SaleQuery extends PageQuery {
  storeId?: number;
  merchantId?: number;
  status?: string;
  keyword?: string;
  startDate?: string;
  endDate?: string;
  businessChannel?: 'STORE' | 'WAREHOUSE' | 'MALL' | '';
}

export interface SaleDetail {
  order: SaleOrderVO;
  items: any[];
  salespersons: any[];
  storeName: string;
  merchantName?: string;
  warehouseName?: string;
  operatorName?: string;
}

export interface WorkbenchStats {
  todayOrderCount: number;
  todayQty: number;
  todayAmount: string;
  storeCount: number;
  merchantCount: number;
  productCount: number;
}
