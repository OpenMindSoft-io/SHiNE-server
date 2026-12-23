import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { publicLikeCount, hasLikeStatistics } from '../js/services/public-like-count.js';

test('обычные лайки исключают сияющих и неосновные аккаунты', () => {
  const post = { likesCount: 20, primaryLikesCount: 5, shiningLikesCount: 2 };
  assert.equal(publicLikeCount(post), 3);
  assert.equal(publicLikeCount({primaryLikesCount: 1, shiningLikesCount: 2}), 0);
  assert.equal(hasLikeStatistics(post), true);
  assert.equal(publicLikeCount({ likesCount: 20, primaryLikesCount: 0 }), 0);
  assert.equal(hasLikeStatistics({ likesCount: 20, primaryLikesCount: 0 }), true);
  assert.equal(publicLikeCount({ likesCount: 20 }), 0);
  assert.equal(publicLikeCount({ primaryLikesCount: -1 }), 0);
  assert.equal(publicLikeCount({ primaryLikesCount: 'invalid' }), 0);
  assert.equal(hasLikeStatistics({ likesCount: 0, primaryLikesCount: 0 }), false);
});

test('feed and both thread layouts use the public count and keep stats accessible', () => {
  const src = name => readFileSync(new URL(`../js/pages/${name}`, import.meta.url), 'utf8');
  const feed = src('channel-view.js');
  const thread = src('channel-thread-view.js');
  assert.match(feed, /likesStatsButton\.textContent = String\(publicLikeCount\(post\)\)/);
  assert.equal((feed.match(/hasLikeStatistics\(post\) \? \[likesStatsButton\]/g) || []).length, 1);
  assert.equal((thread.match(/const likes = publicLikeCount\(node\);/g) || []).length, 2);
  assert.match(thread, /commentLikeStats\.textContent = String\(likes\)/);
  assert.equal((thread.match(/hasLikeStatistics\(node\)/g) || []).length, 2);
  for (const page of [feed,thread]) {
    assert.match(page, /viewerShining && .*shining-count">☀/);
    assert.match(page, /discussionButton, repostButton\);/);
    assert.match(page, /actions.append\(support(Btn|Button), shareButton\);/);
  }
  assert.match(feed, /counts: post/);
  assert.match(thread, /showLikeStatistics\(\{ counts: node, viewerShining: handlers.viewerShining \}\)/);
});

test('счётчик сияющих открывает статистику отдельно от изменения реакции', async () => {
  const { attachShiningCounter } = await import('../js/components/like-action-sheet.js');
  const previous = globalThis.document;
  let inserted, clicks=0;
  try {
    globalThis.document = {createElement:()=>({append(){},addEventListener(_,cb){this.click=cb;}})};
    attachShiningCounter({querySelector:()=>({}), before:el=>{inserted=el;}},{click(){clicks++;}});
    inserted.click({stopPropagation(){}});
    assert.equal(clicks,1);
  } finally { globalThis.document=previous; }
});
