import { describe, expect, it } from 'vitest';
import { importBatchStatusLabel, saleSourceLabel } from './mallSaleImportUtils';

describe('mallSaleImportUtils', () => {
  it('distinguishes mall imports from scan and OCR sales', () => {
    expect(saleSourceLabel('mall')).toBe('商城补报');
    expect(saleSourceLabel('ocr')).toBe('OCR 识别');
    expect(saleSourceLabel('scan')).toBe('扫码');
  });

  it('formats batch states for operators', () => {
    expect(importBatchStatusLabel('SUCCESS')).toBe('成功');
    expect(importBatchStatusLabel('FAILED')).toBe('校验/写入失败');
    expect(importBatchStatusLabel('PROCESSING')).toBe('处理中');
  });
});
