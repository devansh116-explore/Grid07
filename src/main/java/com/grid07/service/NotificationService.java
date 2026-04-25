package com.grid07.service;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Phase 3 — Notification Engine.
 *
 * Flow when a bot interacts with a user's post:
 *   1. Check notif_cooldown:user_{id} key in Redis.
 *   2a. Key ABSENT  → Send immediate "Push Notification", set 15-min cooldown.
 *   2b. Key PRESENT → Append to user:{id}:pending_notifs list (deferred batch).
 *
 * The CRON sweeper (NotificationSweeper) drains the pending list every 5 min.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private static final Duration NOTIF_COOLDOWN_TTL = Duration.ofMinutes(15);

    private final RedisTemplate<String, String> redisTemplate;

    /**
     * Called whenever a bot interacts with a post owned by a human user.
     *
     * @param userId  the human post owner who should be notified
     * @param botName the bot's display name for the notification message
     * @param postId  the post being interacted with
     */
    public void handleBotInteractionNotification(Long userId, String botName, Long postId) {
        String cooldownKey   = RedisKeys.notifCooldown(userId);
        String pendingKey    = RedisKeys.pendingNotifs(userId);
        String notifMessage  = "Bot " + botName + " replied to your post #" + postId;

        Boolean cooldownActive = redisTemplate.hasKey(cooldownKey);

        if (Boolean.TRUE.equals(cooldownActive)) {
            // User already got a notification recently → queue for batch
            redisTemplate.opsForList().rightPush(pendingKey, notifMessage);
            log.info("[NOTIF] Queued pending notification for user={}: \"{}\"", userId, notifMessage);
        } else {
            // No cooldown → fire immediate notification and start cooldown
            log.info("[NOTIF] Push Notification Sent to User {}: \"{}\"", userId, notifMessage);
            redisTemplate.opsForValue().set(cooldownKey, "1", NOTIF_COOLDOWN_TTL);
        }
    }
}
