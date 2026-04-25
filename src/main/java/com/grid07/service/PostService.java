package com.grid07.service;

import com.grid07.dto.CommentRequest;
import com.grid07.dto.PostRequest;
import com.grid07.entity.*;
import com.grid07.exception.*;
import com.grid07.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private final PostRepository        postRepository;
    private final CommentRepository     commentRepository;
    private final PostLikeRepository    postLikeRepository;
    private final UserRepository        userRepository;
    private final BotRepository         botRepository;
    private final GuardrailService      guardrailService;
    private final ViralityService       viralityService;
    private final NotificationService   notificationService;

    // ── Create Post ───────────────────────────────────────────────────────────

    @Transactional
    public Post createPost(PostRequest req) {
        validateAuthor(req.authorId, req.authorType);

        Post post = Post.builder()
                .authorId(req.authorId)
                .authorType(req.authorType)
                .content(req.content)
                .build();

        return postRepository.save(post);
    }

    // ── Add Comment ───────────────────────────────────────────────────────────

    /**
     * Core flow for bot comments (the heavily guarded path):
     *
     *  1. Verify post exists.
     *  2. Verify vertical cap (depth ≤ 20)          — pure arithmetic.
     *  3. Atomic INCR horizontal cap (bot_count)     — Redis atomic.
     *  4. Atomic SET NX cooldown key                 — Redis atomic.
     *  5. Persist comment to PostgreSQL.             — only if 1-4 pass.
     *  6. Update virality score in Redis.
     *  7. Trigger notification engine.
     *
     * If step 5 (DB write) fails, we roll back the bot_count in Redis.
     */
    @Transactional
    public Comment addComment(Long postId, CommentRequest req) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));

        boolean isBot = req.authorType == Post.AuthorType.BOT;

        if (isBot) {
            // ── Guardrail checks (Redis gatekeeper) ───────────────────────────

            // 1. Vertical cap
            guardrailService.checkDepthLevel(req.depthLevel);

            // 2. Horizontal cap — INCR first, check after (atomic)
            guardrailService.checkAndIncrementBotCount(postId);

            // 3. Cooldown cap — requires postOwnerUserId
            Long ownerUserId = resolvePostOwnerUserId(post, req.postOwnerUserId);
            if (ownerUserId != null) {
                try {
                    guardrailService.checkAndSetBotHumanCooldown(req.authorId, ownerUserId);
                } catch (GuardrailViolationException e) {
                    // Cooldown fired after bot_count was already incremented — roll back
                    guardrailService.rollbackBotCount(postId);
                    throw e;
                }
            }

            // ── Persist to DB (source of truth) ───────────────────────────────
            Comment comment;
            try {
                comment = saveComment(postId, req);
            } catch (Exception e) {
                // DB write failed — roll back Redis counter
                guardrailService.rollbackBotCount(postId);
                throw new RuntimeException("Failed to save comment; Redis state rolled back.", e);
            }

            // ── Post-success side effects ──────────────────────────────────────
            viralityService.addBotReplyPoints(postId);

            // Notify human post owner if the post belongs to a USER
            if (post.getAuthorType() == Post.AuthorType.USER && ownerUserId != null) {
                Bot bot = botRepository.findById(req.authorId)
                        .orElse(null);
                String botName = bot != null ? bot.getName() : "Bot#" + req.authorId;
                notificationService.handleBotInteractionNotification(ownerUserId, botName, postId);
            }

            return comment;

        } else {
            // ── Human comment — no guardrails needed ──────────────────────────
            Comment comment = saveComment(postId, req);
            viralityService.addHumanCommentPoints(postId);
            return comment;
        }
    }

    // ── Like a Post ───────────────────────────────────────────────────────────

    @Transactional
    public void likePost(Long postId, Long userId) {
        postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));

        userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));

        if (postLikeRepository.existsByPostIdAndUserId(postId, userId)) {
            throw new DuplicateActionException("User " + userId + " has already liked post " + postId);
        }

        postLikeRepository.save(PostLike.builder()
                .postId(postId)
                .userId(userId)
                .build());

        viralityService.addHumanLikePoints(postId);
        log.info("[LIKE] User={} liked post={}", userId, postId);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private Comment saveComment(Long postId, CommentRequest req) {
        return commentRepository.save(Comment.builder()
                .postId(postId)
                .authorId(req.authorId)
                .authorType(req.authorType)
                .content(req.content)
                .depthLevel(req.depthLevel)
                .build());
    }

    /**
     * Resolves the human owner's userId for cooldown checks.
     * If the caller supplied postOwnerUserId explicitly, use that.
     * Otherwise derive it from the post itself (only works if post author is a USER).
     */
    private Long resolvePostOwnerUserId(Post post, Long suppliedOwnerUserId) {
        if (suppliedOwnerUserId != null) {
            return suppliedOwnerUserId;
        }
        if (post.getAuthorType() == Post.AuthorType.USER) {
            return post.getAuthorId();
        }
        return null; // Bot-authored post — no human to cool down against
    }

    private void validateAuthor(Long authorId, Post.AuthorType type) {
        if (type == Post.AuthorType.USER) {
            userRepository.findById(authorId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found: " + authorId));
        } else {
            botRepository.findById(authorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Bot not found: " + authorId));
        }
    }
}
