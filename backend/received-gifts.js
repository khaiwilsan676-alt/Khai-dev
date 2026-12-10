"use strict";

function recipientKeys(record) {
  const values = [
    record?.recipientId,
    ...(Array.isArray(record?.recipientIds) ? record.recipientIds : [])
  ];
  return [...new Set(values.map((value) => String(value || "").trim()).filter(Boolean))];
}

function attachReceivedGiftsToUsers(users, records) {
  if (!Array.isArray(users)) return [];
  if (!Array.isArray(records) || records.length === 0) {
    return users.map((user) => ({ ...user, receivedGifts: [] }));
  }

  const byRecipient = new Map();
  records.forEach((record, index) => {
    const recordKey = String(record?._id || "").trim() || `record-${index}`;
    const storedCount = Number(record?.count || 0);
    const count = Number.isFinite(storedCount) && storedCount > 0
      ? storedCount
      : (Array.isArray(record?.transferIds) ? record.transferIds.length : 0);
    const image = String(record?.giftImage || "").trim();
    if (!Number.isFinite(count) || count <= 0 || !image) return;

    const gift = {
      name: String(record?.giftName || "Gift"),
      image,
      count
    };
    for (const recipient of recipientKeys(record)) {
      if (!byRecipient.has(recipient)) byRecipient.set(recipient, new Map());
      byRecipient.get(recipient).set(recordKey, gift);
    }
  });

  return users.map((user) => {
    const identities = [
      user?.uid, user?.id, user?.appLongId, user?.accountId,
      user?.accountNumber, user?.displayUserNumber, user?.displayAccountNumber,
      user?.["Account Number"], user?.["Account ID"]
    ].map((value) => String(value || "").trim()).filter(Boolean);
    const seenRecords = new Set();
    const totalsByImage = new Map();

    for (const identity of identities) {
      for (const [recordKey, gift] of byRecipient.get(identity) || []) {
        if (seenRecords.has(recordKey)) continue;
        seenRecords.add(recordKey);
        const previous = totalsByImage.get(gift.image);
        totalsByImage.set(gift.image, previous
          ? { ...previous, count: previous.count + gift.count }
          : { ...gift });
      }
    }
    return { ...user, receivedGifts: [...totalsByImage.values()] };
  });
}

module.exports = { attachReceivedGiftsToUsers };
