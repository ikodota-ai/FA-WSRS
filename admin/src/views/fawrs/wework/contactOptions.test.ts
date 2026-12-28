import { describe, expect, it } from 'vitest';
import { mergeContactUserids, splitContactUserids } from './contactOptions';

describe('splitContactUserids', () => {
  it('splits English and Chinese commas, trims whitespace and removes duplicates', () => {
    expect(splitContactUserids(' zhangsan, lisi，zhangsan,,  ')).toEqual(['zhangsan', 'lisi']);
  });

  it('keeps blank configuration as an empty list', () => {
    expect(splitContactUserids(null)).toEqual([]);
  });
});

describe('mergeContactUserids', () => {
  it('keeps saved historical ids and appends newly synced ids in order', () => {
    expect(mergeContactUserids(['old-user'], ['zhangsan', 'old-user', 'lisi'])).toEqual([
      'old-user',
      'zhangsan',
      'lisi'
    ]);
  });
});
