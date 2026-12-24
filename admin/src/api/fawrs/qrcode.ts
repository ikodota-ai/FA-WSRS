import request from '@/utils/request';
import { AxiosPromise } from 'axios';

export type QrcodePrizeAmountType = 'fixed' | 'random';
export type QrcodePrizeQuantityMode = 'auto' | 'manual';

export interface QrcodePrize {
  id?: number;
  activityId?: number;
  name: string;
  amountType: QrcodePrizeAmountType;
  amountFen?: number | null;
  minFen?: number | null;
  maxFen?: number | null;
  probabilityBp: number;
  totalQty: number;
  occupiedQty?: number;
  remainingQty?: number;
  successQty?: number;
  pendingQty?: number;
  failedQty?: number;
  isFallback: '0' | '1';
  status: '0' | '1';
  sortNo?: number;
}

// 活码活动分页
export function pageQrcodeActivity(query: { pageNum: number; pageSize: number; keyword?: string; status?: string }) {
  return request({
    url: '/fawrs/qrcode/activity/page',
    method: 'get',
    params: query
  });
}

// 活码活动详情
export function getQrcodeActivity(id: number): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'get'
  });
}

export function getQrcodeActivityRuleConfig(): AxiosPromise {
  return request({
    url: '/fawrs/qrcode/activity/rule-config',
    method: 'get'
  });
}

// 新建活码活动
export function createQrcodeActivity(data: any): AxiosPromise {
  return request({
    url: '/fawrs/qrcode/activity',
    method: 'post',
    data
  });
}

// 编辑活码活动
export function editQrcodeActivity(id: number, data: any): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'put',
    data
  });
}

// 活动状态流转（1启用/2停用/3结束）
export function changeQrcodeActivityStatus(id: number, status: string): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}/status/${status}`,
    method: 'put'
  });
}

// 删除活码活动（仅草稿）
export function deleteQrcodeActivity(id: number): AxiosPromise {
  return request({
    url: `/fawrs/qrcode/activity/${id}`,
    method: 'delete'
  });
}

export interface GenerateCodeItem {
  barcodeId?: number;
  skuId: number;
  quantity: number;
  seqLen: number;
  batchName?: string;
}

export interface GenerateCodeMode {
  traceEnabled?: boolean;
  itemEnabled?: boolean;
  tracePrefix?: string;
}

export interface QrcodeSkuOption {
  barcodeId?: number;
  skuId: number;
  productId: number;
  brand?: string;
  productCode?: string;
  productName?: string;
  colorName?: string;
  sizeName?: string;
  retailPrice?: number;
  barcode?: string;
}

export interface QrcodePrintTemplate {
  id?: number;
  name: string;
  widthMm: number;
  heightMm: number;
  marginMm: number;
  qrSizeMm: number;
  layout: 'qr_left' | 'qr_top';
  fontSizePt: number;
  showFields: string;
  designJson?: string | null;
  footerText?: string;
  isDefault: '0' | '1';
}

export type QrcodeLabelFieldType =
  | 'qrcode'
  | 'itemBarcode'
  | 'brand'
  | 'productCode'
  | 'productName'
  | 'colorName'
  | 'sizeName'
  | 'retailPrice'
  | 'barcode'
  | 'traceCode'
  | 'itemCode'
  | 'footer';

export type QrcodeErrorCorrectionLevel = 'L' | 'M' | 'Q' | 'H';

export interface QrcodeLabelElement {
  id: string;
  type: QrcodeLabelFieldType;
  x: number;
  y: number;
  w: number;
  h: number;
  fontSizePt: number;
  bold: boolean;
  align: 'left' | 'center' | 'right';
  showLabel: boolean;
  errorCorrectionLevel?: QrcodeErrorCorrectionLevel;
}

export interface QrcodeLabelDesign {
  version: 1;
  elements: QrcodeLabelElement[];
}

// 当前企业可发码 SKU
export function pageQrcodeSku(query: { pageNum: number; pageSize: number; keyword?: string }) {
  return request({
    url: '/fawrs/qrcode/sku/options',
    method: 'get',
    params: query
  });
}

// 按 SKU 生成溯源码
export function generateQrcodeBatch(
  data: GenerateCodeMode & {
    activityId: number;
    batchName?: string;
    items: GenerateCodeItem[];
  }
): AxiosPromise<number> {
  return request({
    url: '/fawrs/qrcode/batch/generate',
    method: 'post',
    data
  });
}

// 按条码行生成溯源码；相同批次名称合并，不同批次名称分别建批次
export function generateQrcodeRows(
  data: GenerateCodeMode & {
    activityId: number;
    batchName?: string;
    items: GenerateCodeItem[];
  }
): AxiosPromise<any[]> {
  return request({
    url: '/fawrs/qrcode/batch/generate-rows',
    method: 'post',
    data
  });
}

// 批次分页
export function pageQrcodeBatch(query: { pageNum: number; pageSize: number; activityId: number }) {
  return request({
    url: '/fawrs/qrcode/batch/page',
    method: 'get',
    params: query
  });
}

// Excel 导入生成
export function importQrcodeBatch(activityId: number, file: File): AxiosPromise {
  const form = new FormData();
  form.append('file', file);
  return request({
    url: `/fawrs/qrcode/batch/import?activityId=${activityId}`,
    method: 'post',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' }
  });
}

// 批次 QR zip 下载地址
export function qrcodeZipUrl(batchId: number): string {
  return `/fawrs/qrcode/batch/${batchId}/qrcode.zip`;
}

// 码值 Excel 导出地址
export function qrcodeExportUrl(batchId: number): string {
  return `/fawrs/qrcode/batch/${batchId}/export`;
}

export function listPrintTemplates(): AxiosPromise<QrcodePrintTemplate[]> {
  return request({
    url: '/fawrs/qrcode/print-template/list',
    method: 'get'
  });
}

export function savePrintTemplate(data: QrcodePrintTemplate, id?: number): AxiosPromise<number> {
  return request({
    url: id ? `/fawrs/qrcode/print-template/${id}` : '/fawrs/qrcode/print-template',
    method: id ? 'put' : 'post',
    data
  });
}

export function deletePrintTemplate(id: number): AxiosPromise<void> {
  return request({
    url: `/fawrs/qrcode/print-template/${id}`,
    method: 'delete'
  });
}

export function qrcodePrintHtmlUrl(
  batchId: number,
  params: {
    templateId?: number;
    skuId?: number;
    seqStart?: number;
    seqEnd?: number;
  }
): string {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null) {
      query.append(key, String(value));
    }
  });
  const suffix = query.toString();
  return `/fawrs/qrcode/batch/${batchId}/print.html${suffix ? `?${suffix}` : ''}`;
}

export function qrcodeLabelImagesZipUrl(
  batchId: number,
  params: {
    templateId?: number;
    skuId?: number;
    seqStart?: number;
    seqEnd?: number;
  }
): string {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null) {
      query.append(key, String(value));
    }
  });
  const suffix = query.toString();
  return `/fawrs/qrcode/batch/${batchId}/label-images.zip${suffix ? `?${suffix}` : ''}`;
}

// 鉴权获取自包含打印 HTML；错误响应也按文本接收，由调用方识别。
export function getQrcodePrintHtml(
  batchId: number,
  params: {
    templateId?: number;
    skuId?: number;
    seqStart?: number;
    seqEnd?: number;
  }
): AxiosPromise<string> {
  return request({
    url: qrcodePrintHtmlUrl(batchId, params),
    method: 'get',
    responseType: 'text'
  });
}
