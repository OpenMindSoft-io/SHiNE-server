// Public channel URLs use one-based publication positions, not blockchain block numbers.
// Match ChannelsReadSupport.channelPosts: one canonical SHiNE chain, original block_number ASC.
// Timestamps, edit versions, Arweave arrival and lineStep do not define public ordinals.
function messageTimestamp(message) {
  const value = Number(message?.timestampMs ?? message?.createdAtMs ?? 0);
  return Number.isFinite(value) ? value : 0;
}

function blockNumber(message) {
  const value = Number(message?.messageRef?.blockNumber ?? message?.blockNumber);
  return Number.isSafeInteger(value) ? value : 0;
}

export function compareShineBlockOrder(a, b) {
  return blockNumber(a) - blockNumber(b);
}

// Retain chronological ordering for legacy nonpublic views (including merged private chats).
export function compareMessageTimeOrder(a, b) {
  return messageTimestamp(a) - messageTimestamp(b) || compareShineBlockOrder(a, b);
}

export function sortedChannelPublications(messages = [], { chronological = false } = {}) {
  return [...messages].sort(chronological ? compareMessageTimeOrder : compareShineBlockOrder);
}

export function parsePublicationOrdinal(value) {
  const text = String(value ?? '').trim();
  if (!/^[1-9][0-9]*$/.test(text)) return null;
  const number = Number(text);
  return Number.isSafeInteger(number) ? number : null;
}

export function publicationAtOrdinal(messages, ordinal, options) {
  const value = parsePublicationOrdinal(ordinal);
  if (!value) return null;
  return sortedChannelPublications(messages, options)[value - 1] || null;
}

export function ordinalForPublication(messages, reference, options) {
  if (!reference) return null;
  const number = Number(reference.blockNumber);
  const hash = String(reference.blockHash || '').trim().toLowerCase();
  const owner = String(reference.blockchainName || '').trim().toLowerCase();
  const i = sortedChannelPublications(messages, options).findIndex((item) => {
    const ref = item?.messageRef;
    if (Number(ref?.blockNumber) !== number) return false;
    if (hash && String(ref?.blockHash || '').trim().toLowerCase() !== hash) return false;
    if (owner && String(item?.authorBlockchainName || '').trim().toLowerCase() !== owner) return false;
    return true;
  });
  return i < 0 ? null : i + 1;
}
