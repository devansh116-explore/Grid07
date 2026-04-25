package com.grid07.scheduler;

import com.grid07.config.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Phase 3 — CRON Sweeper.
 *
 * Runs every 5 minutes (simulates the 15-min production window).
 * Finds all users with pending notifications, pops+summarises them,
 * then clears the Redis list.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationSweeper {

    private final RedisTemplate<String, String> redisTemplate;

    /**
     * Fires every 5 minutes.
     * cron = "0 * /5 * * * *"  (every 5 min on the minute)
     */
    @Scheduled(cron = "0 */5 * * * *")
    public void sweepPendingNotifications() {
        log.info("[SWEEPER] Starting pending-notification sweep...");

        // SCAN for all pending-notification list keys
        Set<String> keys = redisTemplate.keys(RedisKeys.PENDING_NOTIFS_PATTERN);

        if (keys == null || keys.isEmpty()) {
            log.info("[SWEEPER] No pending notifications found.");
            return;
        }

        int totalUsersNotified = 0;

        for (String pendingKey : keys) {
            // Extract userId from key pattern: "user:{userId}:pending_notifs"
            String userId = pendingKey.split(":")[1];

            // LRANGE — fetch all pending messages atomically, then DEL the key
            List<String> messages = redisTemplate.opsForList()
                    .range(pendingKey, 0, -1);

            if (messages == null || messages.isEmpty()) {
                redisTemplate.delete(pendingKey);
                continue;
            }

            // Build summarised message
            String summary = buildSummary(messages);
            log.info("[SWEEPER] Summarised Push Notification for user {}: {}", userId, summary);

            // Clear the processed list
            redisTemplate.delete(pendingKey);
            totalUsersNotified++;
        }

        log.info("[SWEEPER] Sweep complete. Notified {} user(s).", totalUsersNotified);
    }

    /**
     * Builds a human-readable summary from a list of bot notification messages.
     *
     * Examples:
     *   1 message  → "Bot Alpha replied to your post #5"
     *   3 messages → "Summarised Push Notification: Bot Alpha and 2 others interacted with your posts."
     */
    private String buildSummary(List<String> messages) {
        if (messages.size() == 1) {
            return messages.get(0);
        }

        // Extract the first bot name from the first message for the summary header
        String firstMessage = messages.get(0);
        // Message format: "Bot {name} replied to your post #{id}"
        String firstBotName = extractBotName(firstMessage);
        int othersCount = messages.size() - 1;

        return "Summarised Push Notification: " + firstBotName
                + " and " + othersCount + " others interacted with your posts.";
    }

    private String extractBotName(String message) {
        // "Bot Alpha replied to your post #5" → "Bot Alpha"
        int replyIdx = message.indexOf(" replied");
        return replyIdx > 0 ? message.substring(0, replyIdx) : "A bot";
    }
}
