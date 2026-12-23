import test from 'node:test';
import assert from 'node:assert/strict';
import { dmBubbleSpacing } from '../js/services/dm-history.js';

test('Интервалы серии для обоих направлений и разрывы', () => {
  for (const from of ['in', 'out']) {
    const first = { from, timeMs: 1000 };
    for (const [minutes, expected] of [[0,'joined'], [29,'joined'], [30,'medium'], [59,'medium'],
      [60,'medium'], [1439,'medium'], [1440,'normal'], [-1,'normal']]) {
      assert.equal(dmBubbleSpacing(first, { from, timeMs: 1000 + minutes * 60000 }), expected);
    }
    assert.equal(dmBubbleSpacing(null, first), 'normal');
    assert.equal(dmBubbleSpacing(first, null), 'normal');
    assert.equal(dmBubbleSpacing(first, { from: from === 'in' ? 'out' : 'in', timeMs: 1001 }), 'normal');
  }
});
