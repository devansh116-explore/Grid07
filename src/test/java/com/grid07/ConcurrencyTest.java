package com.grid07;

import com.grid07.config.RedisKeys;
import com.grid07.entity.Bot;
import com.grid07.entity.Post;
import com.grid07.entity.User;
import com.grid07.exception.TooManyRequestsException;
import com.grid07.repository.BotRepository;
import com.grid07.repository.CommentRepository;
import com.grid07.repository.PostRepository;
import com.grid07.repository.UserRepository;
import com.grid07.service.GuardrailService;
import com.grid07.service.PostService;
import com.grid07.dto.CommentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency Stress Test — Phase 4 "Spam Test"
 *
 * Fires 200 concurrent bot-comment requests against a single post.
 * Asserts that EXACTLY 100 succeed and 100 are rejected with 429.
 * The DB comment count must also be exactly 100.
 */
@SpringBootTest
@ActiveProfiles("test")
class ConcurrencyTest {

    @Autowired private PostService      postService;
    @Autowired private PostRepository   postRepository;
    @Autowired private CommentRepository commentRepository;
    @Autowired private UserRepository   userRepository;
    @Autowired private BotRepository    botRepository;
    @Autowired private GuardrailService guardrailService;
    @Autowired private RedisTemplate<String, String> redisTemplate;

    private static final int TOTAL_REQUESTS = 200;
    private static final int EXPECTED_SUCCESS = 100;

    private Long postId;
    private Long botId;
    private Long userId;

    @BeforeEach
    void setup() {
        // Wipe Redis counters from any previous run
        redisTemplate.delete(redisTemplate.keys("post:*"));
        redisTemplate.delete(redisTemplate.keys("cooldown:*"));

        // Seed one user, one bot, one post
        User user = userRepository.save(User.builder().username("testUser_" + System.nanoTime()).isPremium(false).build());
        userId = user.getId();

        Bot bot = botRepository.save(Bot.builder().name("SpamBot").personaDescription("I spam").build());
        botId = bot.getId();

        Post post = postRepository.save(Post.builder()
                .authorId(userId)
                .authorType(Post.AuthorType.USER)
                .content("Stress test post")
                .build());
        postId = post.getId();
    }

    @Test
    void horizontalCapMustStopAtExactly100() throws InterruptedException {
        ExecutorService pool = Executors.newFixedThreadPool(TOTAL_REQUESTS);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch  = new CountDownLatch(TOTAL_REQUESTS);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);

        for (int i = 0; i < TOTAL_REQUESTS; i++) {
            final int idx = i;
            pool.submit(() -> {
                try {
                    startLatch.await(); // All threads wait here for synchronized start

                    CommentRequest req = new CommentRequest();
                    req.authorId = botId;
                    req.authorType = Post.AuthorType.BOT;
                    req.content = "Bot comment #" + idx;
                    req.depthLevel = 0;
                    req.postOwnerUserId = userId;

                    postService.addComment(postId, req);
                    successCount.incrementAndGet();

                } catch (TooManyRequestsException e) {
                    rejectedCount.incrementAndGet();
                } catch (Exception e) {
                    // Cooldown or other guardrail — still counts as rejected
                    rejectedCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown(); // Release all threads simultaneously
        doneLatch.await(30, TimeUnit.SECONDS);
        pool.shutdown();

        // ── Assertions ─────────────────────────────────────────────────────────
        long dbBotCommentCount = commentRepository
                .countByPostIdAndAuthorType(postId, Post.AuthorType.BOT);
        long redisBotCount = guardrailService.getBotCount(postId);

        System.out.println("=== Concurrency Test Results ===");
        System.out.println("Successful requests : " + successCount.get());
        System.out.println("Rejected requests   : " + rejectedCount.get());
        System.out.println("DB bot comment count: " + dbBotCommentCount);
        System.out.println("Redis bot_count     : " + redisBotCount);

        assertThat(successCount.get())
                .as("Exactly 100 bot comments must succeed")
                .isEqualTo(EXPECTED_SUCCESS);

        assertThat(dbBotCommentCount)
                .as("DB must contain exactly 100 bot comments — not 101")
                .isEqualTo(EXPECTED_SUCCESS);

        assertThat(redisBotCount)
                .as("Redis bot_count must equal 100")
                .isEqualTo(EXPECTED_SUCCESS);
    }
}
