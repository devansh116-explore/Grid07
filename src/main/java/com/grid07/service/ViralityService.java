package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Updates the Virality Score stored in Redis for a given post.
 *
 * Points:
 *  - Bot Reply    → +1
 *  - Human Like   → +20
 *  - Human Comment → +50
 *
 * Uses INCRBY which is atomic in Redis — no locking required here.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ViralityService {

    private static final long BOT_REPLY_POINTS    = 1L;
    private static final long HUMAN_LIKE_POINTS   = 20L;
    private static final long HUMAN_COMMENT_POINTS = 50L;

    private final RedisTemplate<String, String> redisTemplate;

    public long addBotReplyPoints(Long postId) {
        return increment(postId, BOT_REPLY_POINTS, "BOT_REPLY");
    }

    public long addHumanLikePoints(Long postId) {
        return increment(postId, HUMAN_LIKE_POINTS, "HUMAN_LIKE");
    }

    public long addHumanCommentPoints(Long postId) {
        return increment(postId, HUMAN_COMMENT_POINTS, "HUMAN_COMMENT");
    }

    public Long getScore(Long postId) {
        String raw = redisTemplate.opsForValue().get(RedisKeys.viralityScore(postId));
        return raw == null ? 0L : Long.parseLong(raw);
    }

    // ── private helper ────────────────────────────────────────────────────────

    private long increment(Long postId, long delta, String type) {
        String key = RedisKeys.viralityScore(postId);
        Long newScore = redisTemplate.opsForValue().increment(key, delta);
        log.debug("[VIRALITY] post={} type={} delta=+{} newScore={}", postId, type, delta, newScore);
        return newScore == null ? 0L : newScore;
    }
}
