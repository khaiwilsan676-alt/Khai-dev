"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { GitHubClient } = require("../github-document-db");

test("reuses the numeric prefix index when the refreshed collection SHA is unchanged", async (t) => {
  const originalFetch = global.fetch;
  const originalNow = Date.now;
  const originalToken = process.env.GITHUB_DATA_TOKEN;
  const originalRepository = process.env.GITHUB_DATA_REPOSITORY;
  let now = 1000;
  let sha = "stable-blob-sha";
  let docs = [{ accountId: "12345678", name: "First" }];

  t.after(() => {
    global.fetch = originalFetch;
    Date.now = originalNow;
    if (originalToken === undefined) delete process.env.GITHUB_DATA_TOKEN;
    else process.env.GITHUB_DATA_TOKEN = originalToken;
    if (originalRepository === undefined) delete process.env.GITHUB_DATA_REPOSITORY;
    else process.env.GITHUB_DATA_REPOSITORY = originalRepository;
  });

  process.env.GITHUB_DATA_TOKEN = "test-token";
  process.env.GITHUB_DATA_REPOSITORY = "owner/repo";
  Date.now = () => now;
  global.fetch = async () => ({
    ok: true,
    status: 200,
    json: async () => ({ sha, content: Buffer.from(JSON.stringify({ docs })).toString("base64") }),
  });

  const collection = new GitHubClient().db().collection("users");
  const first = await collection.findByIdentifierPrefix("123", ["accountId"]);
  assert.equal(first.length, 1);
  const originalIndex = collection.cache.identifierPrefixIndex;
  assert.ok(originalIndex instanceof Map);

  now += 1501;
  const second = await collection.findByIdentifierPrefix("1234", ["accountId"]);
  assert.equal(second.length, 1);
  assert.strictEqual(collection.cache.identifierPrefixIndex, originalIndex);

  now += 1501;
  sha = "changed-blob-sha";
  docs = [{ accountId: "98765432", name: "Second" }];
  const third = await collection.findByIdentifierPrefix("987", ["accountId"]);
  assert.equal(third.length, 1);
  assert.equal(third[0].name, "Second");
  assert.notStrictEqual(collection.cache.identifierPrefixIndex, originalIndex);
});
