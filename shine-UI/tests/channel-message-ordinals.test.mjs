import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  sortedChannelPublications, compareShineBlockOrder, compareMessageTimeOrder,
  publicationAtOrdinal, ordinalForPublication,
} from '../js/services/channel-message-ordinals.js';

const owner = 'Aidar@shine-002';
const hash = (n) => n.toString(16).padStart(64, '0');
const post = (n, date, step = n, chain = owner) => ({
  messageRef: { blockNumber: n, blockHash: hash(n) },
  authorBlockchainName: chain, createdAtMs: date, lineStep: step,
  msgSubType: 10, text: 'publication ' + n, versions: [],
});
const ref = p => ({ blockchainName: p.authorBlockchainName, ...p.messageRef });
const numbers = rows => rows.map(p => p.messageRef.blockNumber);

test('public order matches SHiNE block order, irrespective of timestamp, lineStep or input order', () => {
  const first = post(15, 2000, 0), second = post(23, 1000, 5), third = post(41, 1000, 8);
  const input = [third, first, second];
  assert.deepEqual(numbers(sortedChannelPublications(input)), [15, 23, 41]);
  assert.deepEqual(numbers(input), [41, 15, 23], 'must not mutate API/cache arrays');
  for (const [i, p] of [first, second, third].entries()) {
    assert.equal(publicationAtOrdinal(input, i + 1), p);
    assert.equal(ordinalForPublication(input, ref(p)), i + 1);
  }
  assert.equal(ordinalForPublication(input, { ...ref(second), blockHash: hash(999) }), null);
  assert.equal(ordinalForPublication(input, { ...ref(second), blockchainName: 'other@shine-001' }), null);
  assert.equal(publicationAtOrdinal(input, 4), null);
  for (const bad of [0, -1, '01', '1.2', 'NaN']) assert.equal(publicationAtOrdinal(input, bad), null);
});

test('appending a backdated publication and editing existing ones cannot change public numbers', () => {
  const first = post(15, 2000, 0), second = post(23, 1000, 5), third = post(41, 3000, 8);
  const original = [first, second, third];
  const edited = { ...second, text: '', versions: [
    { blockNumber: 23, createdAtMs: 1000 },
    { blockNumber: 50, createdAtMs: 9000 },
  ] };
  const appended = post(55, 1, 10);
  const restored = [appended, edited, third, first];
  for (const p of original) assert.equal(
    ordinalForPublication(restored, ref(p)), ordinalForPublication(original, ref(p)),
  );
  assert.equal(publicationAtOrdinal(restored, 2), edited);
  assert.equal(publicationAtOrdinal(restored, 4), appended);
});

test('public timeline merges metadata by block order without counting it as publications', () => {
  const publications = [post(23, 10), post(15, 20)];
  const items = [
    { blockNumber: 7, timestampMs: 900, type: 'meta' },
    { blockNumber: 21, timestampMs: 1, type: 'meta' },
    ...sortedChannelPublications(publications).map((p, index) => ({
      blockNumber: p.messageRef.blockNumber, timestampMs: p.createdAtMs, type: 'post', number: index + 1,
    })),
  ].sort(compareShineBlockOrder);
  assert.deepEqual(items.map(p => p.blockNumber), [7, 15, 21, 23]);
  assert.deepEqual(items.map(p => p.number), [undefined, 1, undefined, 2]);
});

test('legacy nonpublic chronological mode remains time based across two chains', () => {
  const later = post(8, 2000), earlier = post(100, 1000, 1, 'friend@shine-001');
  const input = [later, earlier];
  assert.deepEqual(sortedChannelPublications(input, { chronological: true }), [earlier, later]);
  assert.deepEqual([...input].sort(compareMessageTimeOrder), [earlier, later]);
  assert.equal(publicationAtOrdinal(input, 1, { chronological: true }), earlier);
  assert.equal(ordinalForPublication(input, ref(earlier), { chronological: true }), 1);
});

test('server API still reads the canonical channel in block order, both UI paths use the shared rule', () => {
  const src = name => readFileSync(new URL(name, import.meta.url), 'utf8');
  const server = src('../../SHiNE-server/shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/handlers/channels/ChannelsReadSupport.java');
  const channelPosts = server.slice(server.indexOf('static List<PostBlock> channelPosts('), server.indexOf('static List<PostBlock> mergeSortedByTime('));
  assert.match(channelPosts, /AND line_code=\?/);
  assert.match(channelPosts, /shine_canonical_fork/);
  assert.match(channelPosts, /ORDER BY block_number\s+"""/);
  for (const kind of ['POST', 'REPOST', 'ENTRYPOINT', 'EXERCISE', 'SERVICE', 'COURSE']) {
    assert.match(channelPosts, new RegExp('MsgSubType.TEXT_' + kind));
  }
  assert.doesNotMatch(channelPosts, /MsgSubType.TEXT_EDIT_POST|MsgSubType.TEXT_CHANNEL_META/);
  const view = src('../js/pages/channel-view.js'), thread = src('../js/pages/channel-thread-view.js');
  assert.match(view, /getChannelMessages\(selector, null, 'asc'/);
  assert.match(view, /selector.publicOrdinalUrlsAllowed\s*\? sortedChannelPublications\(messages\)/);
  assert.match(view, /\.sort\(channelData.selector\?\.publicOrdinalUrlsAllowed \? compareShineBlockOrder : compareMessageTimeOrder\)/);
  assert.match(thread, /getChannelMessages\(sel.channel, null, 'asc'/);
  assert.match(thread, /publicationAtOrdinal\(cachedChannelPayload\?\.messages \|\| \[\], ordinal, \{/);
  assert.match(thread, /ordinalForPublication\(channelPayload\?\.messages \|\| \[\]/);
});
