import { describe, expect, it } from 'vitest';
import {
  chartPixelRatio,
  channelLabel,
  eventTypeLabel,
  filterEvents,
  formatAmount,
  formatEventQty,
  mapProvinceName,
  sourceSharePercents,
  stageScale
} from './screenUtils';
import type { ScreenEvent, ScreenSourceAgg } from '@/api/fawrs/screen';

function event(eventKey: string, direction: ScreenEvent['direction']): ScreenEvent {
  return {
    eventKey,
    eventType: direction === 'IMPORT' ? 'MALL_IMPORT' : 'STORE_REPORT',
    channel: 'STORE',
    direction,
    orderNo: eventKey,
    returnNo: null,
    externalOrderNo: null,
    orderId: 1,
    orgName: '杭州一号店',
    warehouseId: null,
    warehouseName: null,
    operatorName: '张三',
    productSummary: '鞋垫 均色/26 ×1',
    qty: direction === 'RETURN' ? -1 : 1,
    totalAmount: '100.00',
    createTime: '2026-12-30 20:00:00'
  };
}

describe('screenUtils', () => {
  it('labels channels and event types in operator language', () => {
    expect(channelLabel('ALL')).toBe('全部来源');
    expect(channelLabel('WAREHOUSE')).toBe('企业仓库');
    expect(eventTypeLabel('MALL_IMPORT')).toBe('商城导入');
    expect(eventTypeLabel('WAREHOUSE_RETURN')).toBe('仓库退货');
  });

  it('filters events by direction without mutating the source list', () => {
    const events = [event('1', 'SALE'), event('2', 'RETURN'), event('3', 'IMPORT')];
    expect(filterEvents(events, 'ALL')).toHaveLength(3);
    expect(filterEvents(events, 'RETURN').map((item) => item.eventKey)).toEqual(['2']);
    expect(events).toHaveLength(3);
  });

  it('formats sale, return and import quantities with correct signs', () => {
    expect(formatEventQty(2, 'SALE')).toBe('+2');
    expect(formatEventQty(2, 'RETURN')).toBe('-2');
    expect(formatEventQty(-3, 'RETURN')).toBe('-3');
    expect(formatEventQty(3, 'IMPORT')).toBe('3');
  });

  it('shares positive net quantities and keeps negative values at zero width', () => {
    const items: ScreenSourceAgg[] = [
      { channel: 'STORE', orderCount: 1, netQty: 20, totalAmount: '0' },
      { channel: 'WAREHOUSE', orderCount: 1, netQty: 10, totalAmount: '0' },
      { channel: 'MALL', orderCount: 1, netQty: 10, totalAmount: '0' }
    ];
    expect(sourceSharePercents(items)).toEqual({ STORE: 50, WAREHOUSE: 25, MALL: 25 });
    items[0].netQty = -5;
    expect(sourceSharePercents(items)).toEqual({ STORE: 0, WAREHOUSE: 50, MALL: 50 });
  });

  it('scales the design stage and caps chart pixel ratio at two', () => {
    expect(stageScale(1920, 1080)).toBe(1);
    expect(stageScale(3840, 2160)).toBe(2);
    expect(stageScale(1366, 768)).toBeCloseTo(0.7109, 3);
    expect(chartPixelRatio(1, 2)).toBe(2);
    expect(chartPixelRatio(3, 1)).toBe(2);
  });

  it('formats amounts with two decimals and falls back to zero', () => {
    expect(formatAmount('12.3')).toBe('12.30');
    expect(formatAmount(null)).toBe('0.00');
    expect(formatAmount('not-a-number')).toBe('0.00');
  });

  it('normalizes province aliases to China map names', () => {
    expect(mapProvinceName('浙江')).toBe('浙江省');
    expect(mapProvinceName('北京市')).toBe('北京市');
    expect(mapProvinceName('广西')).toBe('广西壮族自治区');
    expect(mapProvinceName('内蒙古自治区')).toBe('内蒙古自治区');
    expect(mapProvinceName('香港')).toBe('香港特别行政区');
    expect(mapProvinceName('未知')).toBe('未知');
  });
});
