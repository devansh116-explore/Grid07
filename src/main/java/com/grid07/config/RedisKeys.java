package com.grid07.config;

/**
 * Centralised Redis key patterns.
 * Keeping them here avoids typos scattered across services.
 */
public final class RedisKeys {

    private RedisKeys() {}

    // ─── Virality Score ───────────────────────────────────────────────────────
    /** post:{postId}:virality_score  →  Long */
    public static String viralityScore(Long postId) {
        return "post:" + postId + ":virality_score";
    }

    // ─── Horizontal Cap (bot reply counter per post) ─────────────────────────
    /** post:{postId}:bot_count  →  Long (max 100) */
    public static String botCount(Long postId) {
        return "post:" + postId + ":bot_count";
    }

    // ─── Cooldown Cap (per bot × per human owner) ────────────────────────────
    /** cooldown:bot_{botId}:human_{humanId}  →  "1"  TTL 600s */
    public static String botHumanCooldown(Long botId, Long humanId) {
        return "cooldown:bot_" + botId + ":human_" + humanId;
    }

    // ─── Notification Throttle ────────────────────────────────────────────────
    /** notif_cooldown:user_{userId}  →  "1"  TTL 900s (15 min) */
    public static String notifCooldown(Long userId) {
        return "notif_cooldown:user_" + userId;
    }

    /** user:{userId}:pending_notifs  →  Redis List of notification strings */
    public static String pendingNotifs(Long userId) {
        return "user:" + userId + ":pending_notifs";
    }

    // ─── Scan patterns ────────────────────────────────────────────────────────
    /** Pattern used by SCAN to find all pending-notification list keys */
    public static final String PENDING_NOTIFS_PATTERN = "user:*:pending_notifs";
}
