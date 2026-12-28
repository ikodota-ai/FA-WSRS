import { describe, expect, it } from 'vitest';
import type { WeworkMember } from '@/api/fawrs/weworkConfig';
import { withCurrentWecomMember } from './wecomProfileOptions';

const zhangsan: WeworkMember = {
  userid: 'zhangsan',
  name: '张三',
  detailAvailable: true,
  bindingDuplicate: false
};

describe('withCurrentWecomMember', () => {
  it('keeps a saved userid visible when the latest member sync did not return it', () => {
    const options = withCurrentWecomMember([], 'zhangsan');

    expect(options).toHaveLength(1);
    expect(options[0]).toMatchObject({ userid: 'zhangsan', detailAvailable: false });
  });

  it('does not duplicate the current member when it already exists', () => {
    const options = withCurrentWecomMember([zhangsan], 'zhangsan');

    expect(options).toHaveLength(1);
    expect(options[0].name).toBe('张三');
  });

  it('ignores an empty userid', () => {
    expect(withCurrentWecomMember([zhangsan], '  ')).toEqual([zhangsan]);
  });
});
