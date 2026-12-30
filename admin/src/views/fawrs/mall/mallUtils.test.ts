import { describe, expect, it } from 'vitest';
import { mallStatusLabel } from './mallUtils';

describe('mallStatusLabel', () => {
  it('labels fulfillment only for traceable items', () => {
    expect(mallStatusLabel('PARTIAL_SHIPPED')).toBe('溯源商品部分发货');
    expect(mallStatusLabel('SHIPPED')).toBe('溯源商品已发完');
    expect(mallStatusLabel('CANCELLED')).toBe('未发货已取消');
  });
});
