package com.grid07.service;

import com.grid07.config.RedisKeys;
import com.grid07.exception.GuardrailViolationException;
import com.grid07.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Implements all three Redis Atomic Lock guardrails from Phase 2.
 *
 * ┌──────────────────────────────────────────────────────────────────────────┐
 * │  THREAD SAFETY GUARANTEE                                                 │
 * │                                                                          │
 * │  1. Horizontal Cap: Redis INCR is a single atomic command — exactly one │
 * │     goroutine (or thread) gets each integer value in sequence. We INCR   │
 * │     first, then check the result. If the returned value > MAX_BOT_COUNT  │
 * │     we DECR immediately to restore state and reject. This means the      │
 * │     counter can never persist a value above MAX_BOT_COUNT even under     │
 * │     200 concurrent requests, because:                                    │
 * │       • Only the thread whose INCR returns exactly 100 proceeds.         │
 * │       • Every thread whose INCR returns >100 decrements and is rejected. │
 * │                                                                          │
 * │  2. Cooldown Cap: Uses SET NX (Set if Not eXists) with an EX TTL — this │
 * │     is a single atomic Redis command. If two threads race, only ONE can  │
 * │     get a true (key did not exist) result; the other gets false.         │
 * │                                                                          │
 * │  3. Vertical Cap: Pure arithmetic check — depth level is supplied by the │
 * │     caller; no Redis needed here.                                        │
 * └──────────────────────────────────────────────────────────────────────────┘
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GuardrailService {

    private static final int MAX_BOT_REPLIES  = 100;
    private static final int MAX_DEPTH        = 20;
    private static final Duration COOLDOWN_TTL = Duration.ofMinutes(10);

    private final RedisTemplate<String, String> redisTemplate;

    // ── 1. Horizontal Cap ─────────────────────────────────────────────────────

    /**
     * Atomically increments the bot-reply counter for the post.
     * Rolls back and throws 429 if the cap of 100 is exceeded.
     *
     * @throws TooManyRequestsException if the post already has 100 bot replies.
     */
    public void checkAndIncrementBotCount(Long postId) {
        String key = RedisKeys.botCount(postId);
        Long count = redisTemplate.opsForValue().increment(key);  // Atomic INCR

        if (count == null) {
            throw new IllegalStateException("Redis INCR returned null for key: " + key);
        }

        if (count > MAX_BOT_REPLIES) {
            // Roll back to keep counter accurate, then reject
            redisTemplate.opsForValue().decrement(key);
            log.warn("[GUARDRAIL] Horizontal cap hit for post={}, count={}", postId, count);
            throw new TooManyRequestsException(
                    "Post " + postId + " has reached the maximum of " + MAX_BOT_REPLIES + " bot replies.");
        }

        log.debug("[GUARDRAIL] bot_count for post={} is now {}", postId, count);
    }

    /**
     * Decrements the bot counter — used if the DB write fails after a
     * successful cap check, to keep Redis and DB in sync.
     */
    public void rollbackBotCount(Long postId) {
        redisTemplate.opsForValue().decrement(RedisKeys.botCount(postId));
        log.debug("[GUARDRAIL] Rolled back bot_count for post={}", postId);
    }

    // ── 2. Vertical Cap ───────────────────────────────────────────────────────

    /**
     * Validates the depth level of a new comment.
     *
     * @throws GuardrailViolationException if depth > 20.
     */
    public void checkDepthLevel(int depthLevel) {
        if (depthLevel > MAX_DEPTH) {
            log.warn("[GUARDRAIL] Vertical cap hit: depthLevel={}", depthLevel);
            throw new GuardrailViolationException(
                    "Comment depth level " + depthLevel + " exceeds the maximum allowed depth of " + MAX_DEPTH + ".");
        }
    }

    // ── 3. Cooldown Cap ───────────────────────────────────────────────────────

    /**
     * Checks whether a bot is on cooldown for a given human user.
     * Uses SET NX EX — a single atomic command — to set the key ONLY if it
     * does not already exist.
     *
     * @throws GuardrailViolationException if the cooldown is still active.
     */
    public void checkAndSetBotHumanCooldown(Long botId, Long humanId) {
        String key = RedisKeys.botHumanCooldown(botId, humanId);

        // setIfAbsent → true if we set the key (first interaction), false if key already existed
        Boolean wasAbsent = redisTemplate.opsForValue()
                .setIfAbsent(key, "1", COOLDOWN_TTL);

        if (Boolean.FALSE.equals(wasAbsent)) {
            log.warn("[GUARDRAIL] Cooldown active for bot={} → human={}", botId, humanId);
            throw new GuardrailViolationException(
                    "Bot " + botId + " is on cooldown and cannot interact with user " + humanId
                    + " for another 10 minutes.");
        }

        log.debug("[GUARDRAIL] Cooldown key set for bot={} → human={} (TTL=10min)", botId, humanId);
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    public Long getBotCount(Long postId) {
        String val = redisTemplate.opsForValue().get(RedisKeys.botCount(postId));
        return val == null ? 0L : Long.parseLong(val);
    }
}
