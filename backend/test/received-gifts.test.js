"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { attachReceivedGiftsToUsers } = require("../received-gifts");

test("attaches gifts stored with recipientId", () => {
  const users = [{ uid: "firebase-1", accountId: "10001" }];
  const records = [{ _id: "g1", recipientId: "10001", giftName: "Rose", giftImage: "rose.png", transferIds: ["a", "b"] }];
  assert.deepEqual(attachReceivedGiftsToUsers(users, records)[0].receivedGifts, [
    { name: "Rose", image: "rose.png", count: 2 }
  ]);
});

test("attaches gifts stored only with recipientIds aliases", () => {
  const users = [{ uid: "firebase-2", accountId: "10002" }];
  const records = [{ _id: "g2", recipientIds: ["firebase-2", "10002"], giftName: "Heart", giftImage: "heart.png", count: 3 }];
  assert.deepEqual(attachReceivedGiftsToUsers(users, records)[0].receivedGifts, [
    { name: "Heart", image: "heart.png", count: 3 }
  ]);
});

test("does not double-count one record when multiple user aliases match", () => {
  const users = [{ uid: "firebase-3", accountId: "10003" }];
  const records = [{ _id: "g3", recipientId: "10003", recipientIds: ["firebase-3"], giftName: "Star", giftImage: "star.png", count: 4 }];
  assert.deepEqual(attachReceivedGiftsToUsers(users, records)[0].receivedGifts, [
    { name: "Star", image: "star.png", count: 4 }
  ]);
});

test("combines separate records for the same gift image", () => {
  const users = [{ id: "user-4" }];
  const records = [
    { _id: "g4a", recipientId: "user-4", giftImage: "rose.png", giftName: "Rose", count: 2 },
    { _id: "g4b", recipientIds: ["user-4"], giftImage: "rose.png", giftName: "Rose", count: 5 }
  ];
  assert.deepEqual(attachReceivedGiftsToUsers(users, records)[0].receivedGifts, [
    { name: "Rose", image: "rose.png", count: 7 }
  ]);
});

test("returns an empty gift list when no gift records exist", () => {
  assert.deepEqual(attachReceivedGiftsToUsers([{ id: "user-5" }], [])[0].receivedGifts, []);
});
