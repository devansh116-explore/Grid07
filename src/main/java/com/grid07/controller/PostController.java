package com.grid07.controller;

import com.grid07.dto.CommentRequest;
import com.grid07.dto.LikeRequest;
import com.grid07.dto.PostRequest;
import com.grid07.entity.Comment;
import com.grid07.entity.Post;
import com.grid07.service.PostService;
import com.grid07.service.ViralityService;
import com.grid07.service.GuardrailService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService      postService;
    private final ViralityService  viralityService;
    private final GuardrailService guardrailService;

    // POST /api/posts
    @PostMapping
    public ResponseEntity<Post> createPost(@Valid @RequestBody PostRequest req) {
        Post created = postService.createPost(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // POST /api/posts/{postId}/comments
    @PostMapping("/{postId}/comments")
    public ResponseEntity<Comment> addComment(
            @PathVariable Long postId,
            @Valid @RequestBody CommentRequest req) {
        Comment comment = postService.addComment(postId, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(comment);
    }

    // POST /api/posts/{postId}/like
    @PostMapping("/{postId}/like")
    public ResponseEntity<Map<String, Object>> likePost(
            @PathVariable Long postId,
            @Valid @RequestBody LikeRequest req) {
        postService.likePost(postId, req.userId);
        long newScore = viralityService.getScore(postId);
        return ResponseEntity.ok(Map.of(
                "message", "Post liked successfully",
                "postId", postId,
                "userId", req.userId,
                "viralityScore", newScore
        ));
    }

    // GET /api/posts/{postId}/virality  — convenience debug endpoint
    @GetMapping("/{postId}/virality")
    public ResponseEntity<Map<String, Object>> getVirality(@PathVariable Long postId) {
        return ResponseEntity.ok(Map.of(
                "postId", postId,
                "viralityScore", viralityService.getScore(postId),
                "botCount", guardrailService.getBotCount(postId)
        ));
    }
}
