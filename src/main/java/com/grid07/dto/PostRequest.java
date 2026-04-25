package com.grid07.dto;

import com.grid07.entity.Post;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;

// ─── Request DTOs ─────────────────────────────────────────────────────────────

public class PostRequest {
    @NotNull(message = "authorId is required")
    public Long authorId;

    @NotNull(message = "authorType is required (USER or BOT)")
    public Post.AuthorType authorType;

    @NotBlank(message = "content must not be blank")
    public String content;
}
