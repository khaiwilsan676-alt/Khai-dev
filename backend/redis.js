const { Redis } = require("@upstash/redis");

let redis = null;
let redis2 = null;

if (process.env.UPSTASH_REDIS_REST_URL && process.env.UPSTASH_REDIS_REST_TOKEN) {
  try {
    redis = new Redis({
      url: process.env.UPSTASH_REDIS_REST_URL,
      token: process.env.UPSTASH_REDIS_REST_TOKEN,
    });
    console.log("Redis client 1 initialized");
  } catch (error) {
    console.error("Failed to initialize Redis client 1:", error);
  }
} else {
  console.log("Redis credentials 1 not provided, primary Redis integration disabled.");
}

// Optional second Redis instance. Configure with UPSTASH_REDIS2_REST_URL and
// UPSTASH_REDIS2_REST_TOKEN in the backend environment.
if (process.env.UPSTASH_REDIS2_REST_URL && process.env.UPSTASH_REDIS2_REST_TOKEN) {
  try {
    redis2 = new Redis({
      url: process.env.UPSTASH_REDIS2_REST_URL,
      token: process.env.UPSTASH_REDIS2_REST_TOKEN,
    });
    console.log("Redis client 2 initialized");
  } catch (error) {
    console.error("Failed to initialize Redis client 2:", error);
  }
} else {
  console.log("Redis credentials 2 not provided, secondary Redis integration disabled.");
}

async function checkSecondaryRedisConnection() {
  if (!redis2) return { configured: false, connected: false };
  try { await redis2.ping(); return { configured: true, connected: true }; }
  catch (error) { console.warn("Redis 2 health check failed:", error.message); return { configured: true, connected: false }; }
}

async function mirrorSecondary(key, value, ttlSeconds = 300) {
  if (!redis2) return false;
  try { await redis2.set(String(key), value, { ex: Math.max(1, Number(ttlSeconds) || 300) }); return true; }
  catch (error) { console.warn("Redis 2 mirror skipped:", error.message); return false; }
}

async function appendSecondary(key, value, ttlSeconds = 604800, maxItems = 500) {
  if (!redis2) return false;
  try {
    // Append, cap and expire the mirror list in one Redis HTTP round-trip.
    const batch = redis2.pipeline();
    batch.rpush(String(key), JSON.stringify(value));
    batch.ltrim(String(key), -Math.max(1, Number(maxItems) || 500), -1);
    batch.expire(String(key), Math.max(1, Number(ttlSeconds) || 604800));
    await batch.exec();
    return true;
  } catch (error) { console.warn("Redis 2 event mirror skipped:", error.message); return false; }
}

async function checkRedisConnection() {
  if (!redis) return { configured: false, connected: false };
  try {
    await redis.ping();
    return { configured: true, connected: true };
  } catch (error) {
    console.warn("Redis health check failed:", error.message);
    return { configured: true, connected: false };
  }
}

async function setOnlineStatus(userId) {
  if (!redis) return;
  try {
    await redis.set(`user:online:${userId}`, "1", { ex: 45 });
  } catch (error) {
    console.error(`Failed to set online status for user ${userId} in Redis 1:`, error.message);
  }
}

async function removeOnlineStatus(userId) {
  if (!redis) return;
  try {
    await redis.del(`user:online:${userId}`);
  } catch (error) {
    console.error(`Failed to remove online status for user ${userId} in Redis 1:`, error.message);
  }
}

async function setSecondaryStatus(userId) {
  if (!redis2) return;
  try {
    await redis2.set(`user:online:${userId}`, "1", { ex: 3600 });
  } catch (error) {
    console.error(`Failed to set online status for user ${userId} in Redis 2:`, error.message);
  }
}

async function removeSecondaryStatus(userId) {
  if (!redis2) return;
  try {
    await redis2.del(`user:online:${userId}`);
  } catch (error) {
    console.error(`Failed to remove online status for user ${userId} in Redis 2:`, error.message);
  }
}

module.exports = {
  redis,
  redis2,
  mirrorSecondary,
  appendSecondary,
  checkSecondaryRedisConnection,
  checkRedisConnection,
  setOnlineStatus,
  removeOnlineStatus,
  setSecondaryStatus,
  removeSecondaryStatus,
};
