export function saleSourceLabel(source?: string) {
  if (source === 'mall') return '商城补报';
  if (source === 'ocr') return 'OCR 识别';
  if (source === 'scan') return '扫码';
  return source || '扫码';
}

export function saleSourceTagType(source?: string) {
  if (source === 'mall') return 'success';
  if (source === 'ocr') return 'warning';
  return 'info';
}

export function importBatchStatusLabel(status?: string) {
  if (status === 'SUCCESS') return '成功';
  if (status === 'FAILED') return '校验/写入失败';
  if (status === 'PROCESSING') return '处理中';
  return status || '-';
}

export function importBatchStatusType(status?: string) {
  if (status === 'SUCCESS') return 'success';
  if (status === 'FAILED') return 'danger';
  if (status === 'PROCESSING') return 'warning';
  return 'info';
}
